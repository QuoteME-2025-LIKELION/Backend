package com.ll.demo.domain.report.dto;

// reason은 문자열로 받아 서비스에서 검증 (잘못된 값도 400 INVALID_REPORT_REQUEST로 응답)
public record QuoteReportRequest(
        String reason,
        String detail,
        Boolean blockAuthor
) {
}
