package com.ll.demo.domain.report.repository;

import com.ll.demo.domain.member.member.entity.Member;
import com.ll.demo.domain.report.entity.QuoteReport;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Set;

public interface QuoteReportRepository extends JpaRepository<QuoteReport, Long> {

    boolean existsByReporterIdAndQuoteId(Long reporterId, Long quoteId);

    // 신고자에게 숨길 명언 ID (목록 조회마다 1회)
    @Query("SELECT r.quote.id FROM QuoteReport r WHERE r.reporter.id = :reporterId")
    Set<Long> findReportedQuoteIds(@Param("reporterId") Long reporterId);

    @Modifying
    @Query("DELETE FROM QuoteReport r WHERE r.reporter = :member OR r.quote IN (SELECT q FROM Quote q WHERE q.author = :member)")
    void deleteAllRelatedToMember(@Param("member") Member member);
}
