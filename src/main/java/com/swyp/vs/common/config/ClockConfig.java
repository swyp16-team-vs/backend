package com.swyp.vs.common.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ClockConfig {

    /** 현재 시각은 이 Clock으로 얻는다. 저장은 UTC, 일자 경계 계산에서만 KST로 변환한다. */
    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
