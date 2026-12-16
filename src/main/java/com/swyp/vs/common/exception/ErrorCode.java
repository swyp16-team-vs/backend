package com.swyp.vs.common.exception;

import org.springframework.http.HttpStatus;

/** 도메인별 {Domain}ErrorCode enum이 구현한다.
 * enum 상수 이름(DOMAIN_REASON)이 응답의 code가 된다. */
public interface ErrorCode {

    String name();

    HttpStatus status();

    String message();
}
