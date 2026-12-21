package com.ll.demo.global.time;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;

// "오늘"·"하루"의 기준(한국 시간 00:00)을 한 곳에서 관리. 시각은 주입된 Clock에서만 읽는다
@Component
@RequiredArgsConstructor
public class KstTime {
    public static final ZoneId ZONE = ZoneId.of("Asia/Seoul");

    private final Clock clock;

    public LocalDate today() {
        return LocalDate.now(clock.withZone(ZONE));
    }

    public LocalDateTime now() {
        return LocalDateTime.now(clock.withZone(ZONE));
    }

    // 오늘 00:00 (포함)
    public LocalDateTime startOfToday() {
        return today().atStartOfDay();
    }

    // 오늘 23:59:59.999999999 (포함). 기존 1일 1명언 체크와 같은 범위
    public LocalDateTime endOfToday() {
        return today().atTime(LocalTime.MAX);
    }
}
