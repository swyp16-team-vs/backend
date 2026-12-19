package com.swyp.vs.reward.service;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * 시각을 옮겨 가며 보상을 검증하는 테스트가 함께 쓰는 시계.
 * 테스트 안의 중첩 설정으로 두면 테스트 클래스마다 컨텍스트(와 MySQL 컨테이너)가 따로 생겨서 최상위 클래스로 둔다.
 */
@TestConfiguration(proxyBeanMethods = false)
class MutableClockConfig {

    @Bean
    @Primary
    MutableClock mutableClock() {
        return new MutableClock();
    }

    static class MutableClock extends Clock {

        private volatile Instant now = Instant.parse("2026-12-01T00:00:00Z");

        void set(Instant instant) {
            now = instant;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
