package com.ll.demo.domain.block.controller;

import com.ll.demo.domain.block.dto.BlockedMemberResponse;
import com.ll.demo.domain.block.service.BlockService;
import com.ll.demo.global.rsData.RsData;
import com.ll.demo.global.security.SecurityUser;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/blocks")
@RequiredArgsConstructor
public class BlockController {

    private final BlockService blockService;

    // 차단
    @PostMapping("/{memberId}")
    public ResponseEntity<RsData<Void>> block(
            @PathVariable Long memberId,
            @AuthenticationPrincipal SecurityUser user
    ) {
        blockService.block(user.getMember(), memberId);
        return ResponseEntity.status(HttpStatus.CREATED).body(RsData.of("201-1", "차단했습니다.", null));
    }

    // 차단 해제
    @DeleteMapping("/{memberId}")
    public ResponseEntity<RsData<Void>> unblock(
            @PathVariable Long memberId,
            @AuthenticationPrincipal SecurityUser user
    ) {
        blockService.unblock(user.getMember(), memberId);
        return ResponseEntity.ok(RsData.of("200", "차단을 해제했습니다.", null));
    }

    // 내가 차단한 목록 (설정 화면)
    @GetMapping
    public ResponseEntity<List<BlockedMemberResponse>> getMyBlocks(@AuthenticationPrincipal SecurityUser user) {
        return ResponseEntity.ok(blockService.getMyBlocks(user.getMember()));
    }
}
