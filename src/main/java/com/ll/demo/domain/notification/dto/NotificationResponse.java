package com.ll.demo.domain.notification.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.ll.demo.domain.notification.entity.Notification;

import java.time.LocalDate;

public record NotificationResponse(
        Long id,
        String type,
        String message,
        Long targetId,
        Long senderId,             // 보낸 회원 ID (발신자가 없는 알림은 null)
        String senderName,
        String senderProfileImage, // 보낸 회원의 프로필 사진 URL (발신자나 사진이 없으면 null)
        String createDate,
        boolean isRead,
        @JsonInclude(JsonInclude.Include.NON_NULL) String quoteDate
) {
    public NotificationResponse(Notification n) {
        this(n, null);
    }

    public NotificationResponse(Notification n, LocalDate quoteDate) {
        this(
                n.getId(),
                n.getType(),
                n.getMessage(),
                n.getTargetId(),
                n.getSender() != null ? n.getSender().getId() : null,
                n.getSender() != null ? n.getSender().getName() : null,
                n.getSender() != null ? blankToNull(n.getSender().getProfileImage()) : null,
                n.getCreateDate().toString(),
                n.getReadDate() != null,
                quoteDate != null ? quoteDate.toString() : null
        );
    }

    // 사진을 제거한 회원은 빈 문자열로 저장되므로 null로 통일
    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}