package com.ll.demo.domain.group.group.dto;

import java.time.LocalDateTime;

// 로그인 없이 보는 미리보기: 멤버 닉네임 등 개인정보는 넣지 않음
public record GroupInviteLinkPreviewResponse(
        Long groupId,
        String name,
        String motto,
        long memberCount,
        int maxMemberCount,
        LocalDateTime expiresAt,
        // 로그인이면 true/false, 비로그인이면 null
        Boolean alreadyMember
) {
}
