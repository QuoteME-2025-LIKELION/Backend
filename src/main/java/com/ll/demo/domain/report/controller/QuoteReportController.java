package com.ll.demo.domain.report.controller;

import com.ll.demo.domain.report.dto.QuoteReportRequest;
import com.ll.demo.domain.report.service.QuoteReportService;
import com.ll.demo.global.rsData.RsData;
import com.ll.demo.global.security.SecurityUser;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/quotes")
@RequiredArgsConstructor
public class QuoteReportController {

    private final QuoteReportService quoteReportService;

    // 명언 신고 (blockAuthor=true면 작성자 차단까지)
    @PostMapping("/{quoteId}/reports")
    public ResponseEntity<RsData<Void>> report(
            @PathVariable Long quoteId,
            @RequestBody(required = false) QuoteReportRequest request,
            @AuthenticationPrincipal SecurityUser user
    ) {
        quoteReportService.report(user.getMember(), quoteId,
                request != null ? request : new QuoteReportRequest(null, null, null));
        return ResponseEntity.status(HttpStatus.CREATED).body(RsData.of("201-1", "신고가 접수되었습니다.", null));
    }
}
