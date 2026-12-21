package com.ll.demo.domain.block.dto;

import com.ll.demo.domain.block.entity.MemberBlock;

import java.time.LocalDateTime;

public record BlockedMemberResponse(
        Long memberId,
        String nickname,
        String profileImageUrl,
        LocalDateTime blockedAt
) {
    public static BlockedMemberResponse from(MemberBlock block) {
        return new BlockedMemberResponse(
                block.getBlocked().getId(),
                block.getBlocked().getNickname(),
                block.getBlocked().getProfileImage(),
                block.getCreateDate()
        );
    }
}
