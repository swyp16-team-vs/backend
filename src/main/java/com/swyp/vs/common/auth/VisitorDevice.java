package com.swyp.vs.common.auth;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** 컨트롤러의 Long 인자에 필터가 확보한 기기 ID를 주입한다.
 * 필터 대상 밖에서는 null이다. */
@Target(ElementType.PARAMETER)
@Retention(RetentionPolicy.RUNTIME)
public @interface VisitorDevice {}
