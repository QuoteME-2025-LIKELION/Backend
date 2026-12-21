package com.ll.demo.domain.poke.poke.service;

import com.ll.demo.domain.friendship.friendship.entity.Friendship;
import com.ll.demo.domain.friendship.friendship.repository.FriendshipRepository;
import com.ll.demo.domain.friendship.friendship.type.FriendshipStatus;
import com.ll.demo.domain.member.member.entity.Member;
import com.ll.demo.domain.member.member.repository.MemberRepository;
import com.ll.demo.domain.notification.repository.NotificationRepository;
import com.ll.demo.domain.poke.repository.PokeRepository;
import com.ll.demo.domain.poke.service.PokeService;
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

// 트랜잭션 롤백 없이 실제 커밋으로 동시성을 확인하고, 끝나면 직접 정리
@SpringBootTest
@ActiveProfiles("test")
class PokeConcurrencyTest {

    @Autowired private PokeService pokeService;
    @Autowired private PokeRepository pokeRepository;
    @Autowired private MemberRepository memberRepository;
    @Autowired private FriendshipRepository friendshipRepository;
    @Autowired private NotificationRepository notificationRepository;
    @Autowired private TransactionTemplate transactionTemplate;

    private final List<Member> created = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        transactionTemplate.executeWithoutResult(status -> {
            for (Member m : created) {
                Member member = memberRepository.findById(m.getId()).orElseThrow();
                pokeRepository.deleteAllByMember(member);
                notificationRepository.deleteAllByMember(member);
                friendshipRepository.deleteAllByMemberOrFriend(member);
            }
            memberRepository.deleteAllById(created.stream().map(Member::getId).toList());
        });
    }

    private Member save(String email) {
        Member m = memberRepository.save(Member.builder().email(email).nickname("동시").password("password123").build());
        created.add(m);
        return m;
    }

    @Test
    @DisplayName("같은 친구에게 동시에 2번 콕 → 1건만 201, 나머지는 409 POKE_ALREADY_SENT_TODAY")
    void concurrentPokes_onlyOneSucceeds() throws Exception {
        Member sender = save("concurrent-sender@test.com");
        Member receiver = save("concurrent-receiver@test.com");
        friendshipRepository.save(Friendship.builder().member(sender).friend(receiver).status(FriendshipStatus.ACCEPTED).build());
        friendshipRepository.save(Friendship.builder().member(receiver).friend(sender).status(FriendshipStatus.ACCEPTED).build());

        int threads = 2;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Object>> results = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            Callable<Object> task = () -> {
                ready.countDown();
                start.await();
                try {
                    return pokeService.poke(sender.getId(), receiver.getId());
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
            if (Boolean.TRUE.equals(r)) success++;
            else failures.add(r);
        }
        pool.shutdown();

        assertThat(success).isEqualTo(1);
        assertThat(failures).hasSize(1);
        assertThat(failures.get(0)).isInstanceOfSatisfying(GlobalException.class,
                ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.POKE_ALREADY_SENT_TODAY));
        assertThat(pokeRepository.countByReceiverId(receiver.getId())).isEqualTo(1);
    }
}
