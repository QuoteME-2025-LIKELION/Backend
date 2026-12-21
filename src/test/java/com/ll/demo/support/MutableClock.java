package com.ll.demo.support;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

// 테스트용 시계: 고정하지 않으면 실제 시각, setKst로 한국 시간 고정
public class MutableClock extends Clock {
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    private volatile Instant fixed;

    public void setKst(LocalDateTime kstDateTime) {
        this.fixed = kstDateTime.atZone(KST).toInstant();
    }

    public void reset() {
        this.fixed = null;
    }

    @Override
    public ZoneId getZone() {
        return KST;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        // KstTime은 항상 KST로 변환하므로 같은 인스턴스를 공유해 고정 시각을 유지
        return this;
    }

    @Override
    public Instant instant() {
        Instant f = fixed;
        return f != null ? f : Instant.now();
    }
}
