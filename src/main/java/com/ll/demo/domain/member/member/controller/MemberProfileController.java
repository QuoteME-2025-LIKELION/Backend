package com.ll.demo.domain.member.member.controller;

import com.ll.demo.domain.member.member.dto.MemberResponse;
import com.ll.demo.domain.member.member.service.MemberAccessService;
import com.ll.demo.global.security.SecurityUser;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// 다른 회원 프로필 (ApiV1MemberController 내부 클래스에서 분리)
@RestController
@RequestMapping("/api/profile")
@RequiredArgsConstructor
public class MemberProfileController {

    private final MemberAccessService memberAccessService;

    // 없는 회원·프로필 미완성·차단 관계는 모두 404 MEMBER_NOT_FOUND (존재 여부를 드러내지 않음)
    @GetMapping("/{id}")
    public ResponseEntity<MemberResponse> getMemberProfile(
            @PathVariable Long id,
            @AuthenticationPrincipal SecurityUser user
    ) {
        return ResponseEntity.ok(new MemberResponse(memberAccessService.getViewableMember(user.getMember(), id)));
    }
}
