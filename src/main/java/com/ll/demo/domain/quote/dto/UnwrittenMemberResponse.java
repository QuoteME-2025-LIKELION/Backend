package com.ll.demo.domain.quote.dto;

public record UnwrittenMemberResponse(
        Long memberId,
        String nickname,
        String profileImage,
        // 내가 오늘(KST) 이 회원에게 콕을 보냈으면 true
        boolean pokedToday
) {}
