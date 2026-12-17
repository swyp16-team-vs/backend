package com.swyp.vs.common.auth;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** 컨트롤러 인자에 Bearer 토큰으로 인증된 회원을 주입한다.
 * 투표 제출에서 회원과 비회원을 모두 받도록 확장한다.
 * */
@Target(ElementType.PARAMETER)
@Retention(RetentionPolicy.RUNTIME)
public @interface LoginUser {

    // origin 검증
    boolean requireOrigin() default false;

    // true이면 Authorization 헤더를 생략한 요청을 비회원으로 허용한다.
    boolean optional() default false;
}
