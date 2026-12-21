package com.ll.demo.domain.group.group.service;

import com.ll.demo.domain.group.group.dto.GroupInviteLinkPreviewResponse;
import com.ll.demo.domain.group.group.dto.GroupInviteLinkResponse;
import com.ll.demo.domain.group.group.entity.Group;
import com.ll.demo.domain.group.group.entity.GroupInviteLink;
import com.ll.demo.domain.group.group.entity.GroupJoinRequest;
import com.ll.demo.domain.group.group.entity.GroupMember;
import com.ll.demo.domain.group.group.entity.JoinStatus;
import com.ll.demo.domain.group.group.repository.GroupInviteLinkRepository;
import com.ll.demo.domain.group.group.repository.GroupJoinRequestRepository;
import com.ll.demo.domain.group.group.repository.GroupMemberRepository;
import com.ll.demo.domain.group.group.repository.GroupRepository;
import com.ll.demo.domain.member.member.entity.Member;
import com.ll.demo.domain.notification.repository.NotificationRepository;
import com.ll.demo.domain.notification.service.NotificationService;
import com.ll.demo.global.exceptions.ErrorCode;
import com.ll.demo.global.exceptions.GlobalException;
import com.ll.demo.global.time.KstTime;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GroupInviteLinkService {
    public static final int VALID_DAYS = 7;
    public static final String JOIN_NOTIFICATION_TYPE = "GROUP_JOIN";
    private static final int TOKEN_BYTES = 32;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final GroupRepository groupRepository;
    private final GroupMemberRepository groupMemberRepository;
    private final GroupJoinRequestRepository groupJoinRequestRepository;
    private final GroupInviteLinkRepository groupInviteLinkRepository;
    private final NotificationService notificationService;
    private final NotificationRepository notificationRepository;
    private final KstTime kstTime;

    // 기존 프론트 주소 설정 (application*.yml의 custom.site.frontUrl)
    @Value("${custom.site.frontUrl}")
    private String frontUrl;

    // 링크 생성 (그룹장 전용): 기존 활성 링크는 revoked
    @Transactional
    public GroupInviteLinkResponse create(Member leader, Long groupId) {
        Group group = groupRepository.findByIdForUpdate(groupId)
                .orElseThrow(() -> new GlobalException(ErrorCode.GROUP_NOT_FOUND));
        validateLeader(group, leader);

        revokeActiveLinks(group);

        GroupInviteLink link = groupInviteLinkRepository.save(GroupInviteLink.builder()
                .group(group)
                .token(newToken())
                .createdBy(leader)
                .expiresAt(kstTime.now().truncatedTo(ChronoUnit.SECONDS).plusDays(VALID_DAYS))
                .build());

        return new GroupInviteLinkResponse(link.getToken(), inviteUrl(link.getToken()), link.getExpiresAt());
    }

    // 현재 활성 링크 비활성화 (그룹장 전용). 활성 링크가 없어도 200
    @Transactional
    public void revoke(Member leader, Long groupId) {
        Group group = groupRepository.findById(groupId)
                .orElseThrow(() -> new GlobalException(ErrorCode.GROUP_NOT_FOUND));
        validateLeader(group, leader);
        revokeActiveLinks(group);
    }

    private void revokeActiveLinks(Group group) {
        groupInviteLinkRepository.findAllByGroupAndRevokedFalse(group).forEach(GroupInviteLink::revoke);
    }

    // 미리보기 (로그인 없이 가능). viewer가 null이면 alreadyMember도 null
    public GroupInviteLinkPreviewResponse preview(String token, Member viewer) {
        GroupInviteLink link = findUsableLink(token);
        Group group = link.getGroup();
        Boolean alreadyMember = viewer == null ? null : groupMemberRepository.existsByGroupAndMember(group, viewer);
        return new GroupInviteLinkPreviewResponse(
                group.getId(),
                group.getName(),
                group.getMotto(),
                groupMemberRepository.countByGroup(group),
                GroupService.MAX_GROUP_MEMBERS,
                link.getExpiresAt(),
                alreadyMember
        );
    }

    // 링크로 즉시 가입 (승인 없음). 그룹 행 비관적 락으로 정원 체크와 추가를 직렬화
    @Transactional
    public Long join(Member member, String token) {
        GroupInviteLink link = findUsableLink(token);
        if (!member.isProfileCompleted()) {
            throw new GlobalException(ErrorCode.PROFILE_NOT_COMPLETED);
        }

        Group group = groupRepository.findByIdForUpdate(link.getGroup().getId())
                .orElseThrow(() -> new GlobalException(ErrorCode.INVITE_LINK_NOT_FOUND));
        if (groupMemberRepository.existsByGroupAndMember(group, member)) {
            throw new GlobalException(ErrorCode.ALREADY_MEMBER);
        }
        if (groupMemberRepository.countByGroup(group) >= GroupService.MAX_GROUP_MEMBERS) {
            throw new GlobalException(ErrorCode.GROUP_FULL);
        }

        // 알림 대상: 가입 전 그룹원
        List<Member> existingMembers = groupMemberRepository.findByGroup(group).stream()
                .map(GroupMember::getMember)
                .toList();

        try {
            groupMemberRepository.saveAndFlush(GroupMember.builder().group(group).member(member).build());
        } catch (DataIntegrityViolationException e) {
            // (group_id, member_id) 유니크: 동시에 같은 회원이 가입
            throw new GlobalException(ErrorCode.ALREADY_MEMBER);
        }

        // 이 그룹에서 이 회원의 대기 중 초대·가입 요청과 그 요청 알림 정리
        List<GroupJoinRequest> pending = groupJoinRequestRepository.findAllByGroupAndRequesterAndStatus(group, member, JoinStatus.PENDING);
        for (GroupJoinRequest request : pending) {
            group.getJoinRequests().remove(request);
            groupJoinRequestRepository.delete(request);
        }
        notificationRepository.deletePendingGroupRequestNotifications(member, group.getId());

        // 기존 그룹원에게 참여 알림 (차단 관계는 NotificationService에서 제외)
        String message = member.getNickname() + "님이 그룹에 참여했습니다.";
        for (Member existing : existingMembers) {
            notificationService.create(existing, member, JOIN_NOTIFICATION_TYPE, message, group.getId());
        }
        return group.getId();
    }

    private GroupInviteLink findUsableLink(String token) {
        GroupInviteLink link = groupInviteLinkRepository.findByToken(token)
                .orElseThrow(() -> new GlobalException(ErrorCode.INVITE_LINK_NOT_FOUND));
        if (!link.isUsableAt(kstTime.now())) {
            throw new GlobalException(ErrorCode.INVITE_LINK_EXPIRED);
        }
        return link;
    }

    private static void validateLeader(Group group, Member member) {
        if (!group.getLeader().getId().equals(member.getId())) {
            throw new GlobalException(ErrorCode.NOT_GROUP_LEADER);
        }
    }

    private String inviteUrl(String token) {
        String base = frontUrl.endsWith("/") ? frontUrl.substring(0, frontUrl.length() - 1) : frontUrl;
        return base + "/groups/invite/" + token;
    }

    // 예측 불가능한 URL-safe 토큰 (43자)
    static String newToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
