package com.swyp.vs.common.auth;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** 컨트롤러의 Long 인자에 visitor_id 쿠키의 기기 id를 주입한다.
 * 쿠키가 없거나 형식이 틀리면 null이다. */
@Target(ElementType.PARAMETER)
@Retention(RetentionPolicy.RUNTIME)
public @interface VisitorDevice {}
