package com.ll.demo.domain.report.entity;

public enum ReportReason {
    SPAM,           // 스팸·홍보
    ABUSE,          // 욕설·비하·혐오
    SEXUAL,         // 음란·선정
    PERSONAL_INFO,  // 개인정보 노출
    OTHER           // 기타 (detail 필수)
}
