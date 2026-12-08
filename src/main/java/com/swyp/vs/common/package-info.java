/** 모든 도메인이 하위 패키지까지 참조할 수 있는 공통 모듈. 도메인 로직을 넣지 않는다. */
@ApplicationModule(type = ApplicationModule.Type.OPEN)
package com.swyp.vs.common;

import org.springframework.modulith.ApplicationModule;
