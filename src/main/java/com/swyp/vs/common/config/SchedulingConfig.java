package com.swyp.vs.common.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** 테스트는 DB를 공유하므로 스케줄링을 끄고 스케줄 메서드를 직접 호출한다. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "vs.scheduling.enabled", havingValue = "true", matchIfMissing = true)
@EnableScheduling
public class SchedulingConfig {}
