package com.ll.demo.domain.group.group.controller;

import com.ll.demo.domain.group.group.dto.GroupInviteJoinResponse;
import com.ll.demo.domain.group.group.dto.GroupInviteLinkPreviewResponse;
import com.ll.demo.domain.group.group.dto.GroupInviteLinkResponse;
import com.ll.demo.domain.group.group.service.GroupInviteLinkService;
import com.ll.demo.global.rsData.RsData;
import com.ll.demo.global.security.SecurityUser;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/groups")
@RequiredArgsConstructor
public class GroupInviteLinkController {

    private final GroupInviteLinkService groupInviteLinkService;

    // 초대 링크 생성 (그룹장 전용, 유효기간 7일, 기존 링크는 비활성화)
    @PostMapping("/{groupId}/invite-links")
    public ResponseEntity<GroupInviteLinkResponse> create(
            @PathVariable Long groupId,
            @AuthenticationPrincipal SecurityUser user
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(groupInviteLinkService.create(user.getMember(), groupId));
    }

    // 현재 활성 링크 비활성화 (그룹장 전용)
    @DeleteMapping("/{groupId}/invite-links")
    public ResponseEntity<RsData<Void>> revoke(
            @PathVariable Long groupId,
            @AuthenticationPrincipal SecurityUser user
    ) {
        groupInviteLinkService.revoke(user.getMember(), groupId);
        return ResponseEntity.ok(RsData.of("200", "초대 링크를 비활성화했습니다.", null));
    }

    // 링크 미리보기 (로그인 없이 가능, SecurityConfig에서 이 GET 경로만 permitAll)
    @GetMapping("/invite-links/{token}")
    public ResponseEntity<GroupInviteLinkPreviewResponse> preview(
            @PathVariable String token,
            @AuthenticationPrincipal SecurityUser user
    ) {
        return ResponseEntity.ok(groupInviteLinkService.preview(token, user != null ? user.getMember() : null));
    }

    // 링크로 가입 (로그인 필요, 승인 없이 즉시 가입)
    @PostMapping("/invite-links/{token}/join")
    public ResponseEntity<GroupInviteJoinResponse> join(
            @PathVariable String token,
            @AuthenticationPrincipal SecurityUser user
    ) {
        return ResponseEntity.ok(new GroupInviteJoinResponse(groupInviteLinkService.join(user.getMember(), token)));
    }
}
