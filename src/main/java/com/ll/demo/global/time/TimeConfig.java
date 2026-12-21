package com.ll.demo.global.time;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.auditing.DateTimeProvider;

import java.time.Clock;
import java.util.Optional;

@Configuration
public class TimeConfig {

    // 테스트는 @Primary Clock을 등록해 시각을 고정한다
    @Bean
    public Clock clock() {
        return Clock.system(KstTime.ZONE);
    }

    // createDate·modifyDate도 같은 Clock(KST) 기준으로 기록
    @Bean
    public DateTimeProvider auditingDateTimeProvider(KstTime kstTime) {
        return () -> Optional.of(kstTime.now());
    }
}
