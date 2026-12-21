package com.ll.demo.domain.notification.service;

import com.ll.demo.domain.member.member.service.MemberAccessService;
import com.ll.demo.domain.notification.entity.Notification;

import java.util.Collection;
import java.util.List;
import java.util.Set;

// 목록·미읽음 개수에서 숨기는 알림 기준 (삭제하지 않고 조회에서만 제외)
// NotificationRepository.countVisibleUnread 쿼리와 같은 기준을 유지할 것
public final class NotificationVisibility {

    // 더 이상 만들지 않는 타입: 좋아요, 친구 요청 거절
    public static final Set<String> HIDDEN_TYPES = Set.of("LIKE", "FRIEND_REJECTED");

    // GROUP_REJECT는 초대 취소 알림에도 쓰여 문구로 거절만 구분
    public static final String GROUP_REJECT_TYPE = "GROUP_REJECT";
    public static final String INVITE_REJECTED_SUFFIX = "그룹 초대를 거절했습니다.";
    public static final String JOIN_REJECTED_SUFFIX = "그룹 가입 요청이 거절되었습니다.";

    // 빈 IN 목록을 피하기 위한 값 (실제 회원 ID와 겹치지 않음)
    private static final Long NO_MEMBER_ID = -1L;

    private NotificationVisibility() {
    }

    public static boolean isVisible(Notification n, Set<Long> hiddenSenderIds) {
        if (n.getType() != null && HIDDEN_TYPES.contains(n.getType())) {
            return false;
        }
        if (isGroupRejection(n)) {
            return false;
        }
        if (n.getSender() == null) {
            return true;
        }
        return MemberAccessService.isExposable(n.getSender()) && !hiddenSenderIds.contains(n.getSender().getId());
    }

    private static boolean isGroupRejection(Notification n) {
        String message = n.getMessage();
        return GROUP_REJECT_TYPE.equals(n.getType()) && message != null
                && (message.endsWith(INVITE_REJECTED_SUFFIX) || message.endsWith(JOIN_REJECTED_SUFFIX));
    }

    public static Collection<Long> inParam(Set<Long> ids) {
        return ids.isEmpty() ? List.of(NO_MEMBER_ID) : ids;
    }
}
