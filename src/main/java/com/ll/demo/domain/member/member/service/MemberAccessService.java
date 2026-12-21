package com.ll.demo.domain.member.member.service;

import com.ll.demo.domain.block.service.BlockService;
import com.ll.demo.domain.member.member.entity.Member;
import com.ll.demo.domain.member.member.repository.MemberRepository;
import com.ll.demo.global.exceptions.ErrorCode;
import com.ll.demo.global.exceptions.GlobalException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Set;

// 다른 회원을 조회·지정할 때 노출 기준을 한 곳에서 적용
// - 프로필 미완성(profileCompleted=false) 회원은 존재 자체가 드러나지 않게 404
// - 차단 관계: 보기는 양방향 404, 행동은 차단한 쪽 403 BLOCKED_MEMBER / 차단당한 쪽 404
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MemberAccessService {

    private final MemberRepository memberRepository;
    private final BlockService blockService;

    // 다른 회원에게 보여도 되는 회원인가 (프로필 완성 여부)
    public static boolean isExposable(Member member) {
        return member != null && member.isProfileCompleted();
    }

    // 프로필 조회 등 "보기" 대상: 없음·미완성·차단 관계(양방향) 모두 404
    public Member getViewableMember(Member viewer, Long targetId) {
        Member target = findExposableOrThrow(targetId);
        if (viewer != null && blockService.isBlockedEitherWay(viewer.getId(), target.getId())) {
            throw new GlobalException(ErrorCode.MEMBER_NOT_FOUND);
        }
        return target;
    }

    // 친구 요청·콕·태그·그룹 초대 등 "행동" 대상
    public Member getInteractableMember(Member actor, Long targetId) {
        Member target = findExposableOrThrow(targetId);
        checkInteractable(actor, target);
        return target;
    }

    // 이미 로딩한 회원(예: 명언 작성자)에 대한 행동 가능 여부
    public void checkInteractable(Member actor, Member target) {
        if (!isExposable(target)) {
            throw new GlobalException(ErrorCode.MEMBER_NOT_FOUND);
        }
        if (actor == null || actor.getId().equals(target.getId())) {
            return;
        }
        // 내가 차단한 회원: 차단 해제 안내용 403
        if (blockService.isBlocking(actor.getId(), target.getId())) {
            throw new GlobalException(ErrorCode.BLOCKED_MEMBER);
        }
        // 나를 차단한 회원: 차단 사실이 드러나지 않게 404
        if (blockService.isBlocking(target.getId(), actor.getId())) {
            throw new GlobalException(ErrorCode.MEMBER_NOT_FOUND);
        }
    }

    // 목록에서 숨길 회원 ID (나와 차단 관계). 요청당 1회 조회 후 메모리에서 필터
    public Set<Long> findHiddenMemberIds(Long viewerId) {
        return blockService.findBlockRelatedMemberIds(viewerId);
    }

    private Member findExposableOrThrow(Long targetId) {
        return memberRepository.findById(targetId)
                .filter(MemberAccessService::isExposable)
                .orElseThrow(() -> new GlobalException(ErrorCode.MEMBER_NOT_FOUND));
    }
}
