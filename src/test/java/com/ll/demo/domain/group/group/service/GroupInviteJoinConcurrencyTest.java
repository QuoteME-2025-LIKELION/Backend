package com.ll.demo.domain.group.group.service;

import com.ll.demo.domain.group.group.entity.Group;
import com.ll.demo.domain.group.group.entity.GroupMember;
import com.ll.demo.domain.group.group.repository.GroupMemberRepository;
import com.ll.demo.domain.group.group.repository.GroupRepository;
import com.ll.demo.domain.member.member.entity.Member;
import com.ll.demo.domain.member.member.repository.MemberRepository;
import com.ll.demo.domain.notification.repository.NotificationRepository;
import com.ll.demo.global.exceptions.ErrorCode;
import com.ll.demo.global.exceptions.GlobalException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

// 실제 커밋으로 정원 경쟁을 확인하고, 끝나면 직접 정리
@SpringBootTest
@ActiveProfiles("test")
class GroupInviteJoinConcurrencyTest {

    @Autowired private GroupInviteLinkService groupInviteLinkService;
    @Autowired private GroupRepository groupRepository;
    @Autowired private com.ll.demo.domain.group.group.repository.GroupInviteLinkRepository groupInviteLinkRepository;
    @Autowired private GroupMemberRepository groupMemberRepository;
    @Autowired private MemberRepository memberRepository;
    @Autowired private NotificationRepository notificationRepository;
    @Autowired private TransactionTemplate transactionTemplate;

    private final List<Long> memberIds = new ArrayList<>();
    private Long groupId;

    @AfterEach
    void cleanUp() {
        transactionTemplate.executeWithoutResult(status -> {
            if (groupId != null) {
                notificationRepository.deleteAllTargetingGroup(groupId);
                groupRepository.findById(groupId).ifPresent(g -> {
                    groupInviteLinkRepository.deleteAllByGroup(g);
                    groupRepository.delete(g);
                });
            }
        });
        transactionTemplate.executeWithoutResult(status -> {
            for (Long id : memberIds) {
                memberRepository.findById(id).ifPresent(m -> {
                    notificationRepository.deleteAllByMember(m);
                    groupMemberRepository.deleteAllByMember(m);
                });
            }
            memberRepository.deleteAllById(memberIds);
        });
    }

    private Member save(String email) {
        Member m = memberRepository.save(Member.builder().email(email).nickname("동시").password("password123").build());
        memberIds.add(m.getId());
        return m;
    }

    @Test
    @DisplayName("4명인 그룹에 링크로 2명이 동시에 가입 → 1명만 성공, 나머지 409 GROUP_FULL, 최종 5명")
    void concurrentJoin_neverExceedsCapacity() throws Exception {
        Member leader = save("cc-leader@test.com");
        Group group = groupRepository.save(Group.builder().name("동시성그룹").leader(leader).build());
        groupId = group.getId();
        groupMemberRepository.save(GroupMember.builder().group(group).member(leader).build());
        for (int i = 0; i < 3; i++) {
            groupMemberRepository.save(GroupMember.builder().group(group).member(save("cc-m" + i + "@test.com")).build());
        }
        Member leaderForLink = memberRepository.findById(leader.getId()).orElseThrow();
        String token = groupInviteLinkService.create(leaderForLink, groupId).token();

        List<Member> joiners = List.of(save("cc-j1@test.com"), save("cc-j2@test.com"));
        ExecutorService pool = Executors.newFixedThreadPool(joiners.size());
        CountDownLatch ready = new CountDownLatch(joiners.size());
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Object>> results = new ArrayList<>();
        for (Member joiner : joiners) {
            Callable<Object> task = () -> {
                ready.countDown();
                start.await();
                try {
                    return groupInviteLinkService.join(joiner, token);
                } catch (Exception e) {
                    return e;
                }
            };
            results.add(pool.submit(task));
        }
        ready.await();
        start.countDown();

        int success = 0;
        List<Object> failures = new ArrayList<>();
        for (Future<Object> f : results) {
            Object r = f.get(30, TimeUnit.SECONDS);
            if (r instanceof Long) success++;
            else failures.add(r);
        }
        pool.shutdown();

        assertThat(success).isEqualTo(1);
        assertThat(failures).singleElement().isInstanceOfSatisfying(GlobalException.class,
                ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.GROUP_FULL));
        assertThat(groupMemberRepository.countByGroup(groupRepository.findById(groupId).orElseThrow())).isEqualTo(5);
    }
}
