package com.ll.demo.domain.group.group.dto;

import java.time.LocalDateTime;

public record GroupInviteLinkResponse(
        String token,
        String inviteUrl,
        LocalDateTime expiresAt
) {
}
