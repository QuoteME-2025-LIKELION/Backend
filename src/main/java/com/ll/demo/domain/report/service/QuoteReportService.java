package com.ll.demo.domain.report.service;

import com.ll.demo.domain.block.service.BlockService;
import com.ll.demo.domain.member.member.entity.Member;
import com.ll.demo.domain.member.member.service.MemberAccessService;
import com.ll.demo.domain.quote.entity.Quote;
import com.ll.demo.domain.quote.repository.QuoteRepository;
import com.ll.demo.domain.report.dto.QuoteReportRequest;
import com.ll.demo.domain.report.entity.QuoteReport;
import com.ll.demo.domain.report.entity.ReportReason;
import com.ll.demo.domain.report.repository.QuoteReportRepository;
import com.ll.demo.global.exceptions.ErrorCode;
import com.ll.demo.global.exceptions.GlobalException;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class QuoteReportService {
    public static final int DETAIL_MAX_LENGTH = 300;

    private final QuoteReportRepository quoteReportRepository;
    private final QuoteRepository quoteRepository;
    private final BlockService blockService;

    // 명언 신고. 신고한 명언은 신고자 목록에서 바로 숨김 (QuoteService에서 필터)
    @Transactional
    public void report(Member reporter, Long quoteId, QuoteReportRequest request) {
        ReportReason reason = parseReason(request);
        String detail = normalizeDetail(request.detail());
        if (reason == ReportReason.OTHER && detail == null) {
            throw new GlobalException(ErrorCode.INVALID_REPORT_REQUEST, "기타 사유는 내용을 입력해 주세요.");
        }
        if (detail != null && detail.codePointCount(0, detail.length()) > DETAIL_MAX_LENGTH) {
            throw new GlobalException(ErrorCode.INVALID_REPORT_REQUEST, "신고 내용은 300자 이내로 입력해 주세요.");
        }

        Quote quote = quoteRepository.findById(quoteId)
                .orElseThrow(() -> new GlobalException(ErrorCode.QUOTE_NOT_FOUND));
        Member author = quote.getAuthor();
        if (author.getId().equals(reporter.getId())) {
            throw new GlobalException(ErrorCode.SELF_REPORT);
        }
        // 프로필 미완성 작성자는 신고·차단 대상으로도 드러내지 않음
        if (!MemberAccessService.isExposable(author)) {
            throw new GlobalException(ErrorCode.MEMBER_NOT_FOUND);
        }
        if (quoteReportRepository.existsByReporterIdAndQuoteId(reporter.getId(), quoteId)) {
            throw new GlobalException(ErrorCode.REPORT_ALREADY_EXISTS);
        }

        try {
            quoteReportRepository.saveAndFlush(QuoteReport.builder()
                    .reporter(reporter)
                    .quote(quote)
                    .reason(reason)
                    .detail(detail)
                    .build());
        } catch (DataIntegrityViolationException e) {
            // 동시 요청: 같은 신고가 먼저 저장됨
            throw new GlobalException(ErrorCode.REPORT_ALREADY_EXISTS);
        }

        // 같은 트랜잭션에서 작성자 차단 (이미 차단했으면 유지)
        if (Boolean.TRUE.equals(request.blockAuthor())) {
            blockService.blockIfAbsent(reporter, author);
        }
    }

    private static ReportReason parseReason(QuoteReportRequest request) {
        if (request == null || request.reason() == null || request.reason().isBlank()) {
            throw new GlobalException(ErrorCode.INVALID_REPORT_REQUEST, "신고 사유를 선택해 주세요.");
        }
        try {
            return ReportReason.valueOf(request.reason().trim());
        } catch (IllegalArgumentException e) {
            throw new GlobalException(ErrorCode.INVALID_REPORT_REQUEST, "지원하지 않는 신고 사유입니다.");
        }
    }

    private static String normalizeDetail(String detail) {
        if (detail == null || detail.isBlank()) {
            return null;
        }
        return detail.strip();
    }
}
