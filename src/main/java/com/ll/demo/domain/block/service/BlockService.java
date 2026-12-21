package com.ll.demo.domain.block.service;

import com.ll.demo.domain.block.dto.BlockedMemberResponse;
import com.ll.demo.domain.block.entity.MemberBlock;
import com.ll.demo.domain.block.repository.MemberBlockRepository;
import com.ll.demo.domain.friendship.friendship.repository.FriendshipRepository;
import com.ll.demo.domain.group.group.entity.GroupJoinRequest;
import com.ll.demo.domain.group.group.entity.InviteType;
import com.ll.demo.domain.group.group.entity.JoinStatus;
import com.ll.demo.domain.group.group.repository.GroupJoinRequestRepository;
import com.ll.demo.domain.member.member.entity.Member;
import com.ll.demo.domain.member.member.repository.MemberRepository;
import com.ll.demo.domain.quote.entity.TagRequestStatus;
import com.ll.demo.domain.quote.repository.QuoteTagRequestRepository;
import com.ll.demo.global.exceptions.ErrorCode;
import com.ll.demo.global.exceptions.GlobalException;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;

// 사용자 차단. 차단 여부 판단은 이 서비스의 메서드로만 한다
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class BlockService {

    private final MemberBlockRepository memberBlockRepository;
    private final MemberRepository memberRepository;
    private final FriendshipRepository friendshipRepository;
    private final GroupJoinRequestRepository groupJoinRequestRepository;
    private final QuoteTagRequestRepository quoteTagRequestRepository;

    // a가 b를 차단했거나 b가 a를 차단했으면 true
    public boolean isBlockedEitherWay(Long a, Long b) {
        if (a == null || b == null || a.equals(b)) {
            return false;
        }
        return memberBlockRepository.existsEitherWay(a, b);
    }

    // blocker가 blocked를 차단했는가 (방향 있음)
    public boolean isBlocking(Long blockerId, Long blockedId) {
        return memberBlockRepository.existsByBlockerIdAndBlockedId(blockerId, blockedId);
    }

    // 나와 차단 관계인 회원 ID (양방향). 목록 필터링용으로 요청당 1회 조회
    public Set<Long> findBlockRelatedMemberIds(Long memberId) {
        return memberBlockRepository.findRelatedMemberIds(memberId);
    }

    @Transactional
    public void block(Member me, Long targetId) {
        if (me.getId().equals(targetId)) {
            throw new GlobalException(ErrorCode.SELF_BLOCK);
        }
        Member target = memberRepository.findById(targetId)
                .filter(Member::isProfileCompleted)
                .orElseThrow(() -> new GlobalException(ErrorCode.MEMBER_NOT_FOUND));
        if (memberBlockRepository.existsByBlockerIdAndBlockedId(me.getId(), targetId)) {
            throw new GlobalException(ErrorCode.ALREADY_BLOCKED);
        }
        saveBlock(me, target);
    }

    // 신고와 함께 차단: 이미 차단했으면 그대로 둔다
    @Transactional
    public void blockIfAbsent(Member me, Member target) {
        if (me.getId().equals(target.getId())
                || memberBlockRepository.existsByBlockerIdAndBlockedId(me.getId(), target.getId())) {
            return;
        }
        saveBlock(me, target);
    }

    private void saveBlock(Member me, Member target) {
        try {
            memberBlockRepository.saveAndFlush(MemberBlock.builder().blocker(me).blocked(target).build());
        } catch (DataIntegrityViolationException e) {
            // 동시 요청: 같은 차단이 먼저 저장됨
            throw new GlobalException(ErrorCode.ALREADY_BLOCKED);
        }
        cleanUpRelations(me, target);
    }

    // 양방향 친구 관계와 두 사람 사이의 대기 중 친구 요청·그룹 초대(가입 요청)·태그 요청 삭제 (알림·푸시 없음)
    private void cleanUpRelations(Member a, Member b) {
        friendshipRepository.deleteAllBetween(a, b);

        List<GroupJoinRequest> pending = groupJoinRequestRepository.findPendingBetween(
                a, b, JoinStatus.PENDING, InviteType.INVITE, InviteType.JOIN_REQUEST);
        for (GroupJoinRequest request : pending) {
            request.getGroup().getJoinRequests().remove(request);
            groupJoinRequestRepository.delete(request);
        }

        quoteTagRequestRepository.deletePendingBetween(a, b, TagRequestStatus.PENDING);
    }

    // 차단 해제: 차단 기록만 삭제하고 친구 관계는 복구하지 않음
    @Transactional
    public void unblock(Member me, Long targetId) {
        if (me.getId().equals(targetId)) {
            throw new GlobalException(ErrorCode.SELF_BLOCK);
        }
        MemberBlock block = memberBlockRepository.findByBlockerIdAndBlockedId(me.getId(), targetId)
                .orElseThrow(() -> new GlobalException(ErrorCode.BLOCK_NOT_FOUND));
        memberBlockRepository.delete(block);
    }

    // 내가 차단한 목록 (최근 차단 순)
    public List<BlockedMemberResponse> getMyBlocks(Member me) {
        return memberBlockRepository.findAllWithBlockedByBlockerId(me.getId()).stream()
                .map(BlockedMemberResponse::from)
                .toList();
    }
}
