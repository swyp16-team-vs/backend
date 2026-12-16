package com.swyp.vs.moderation.service;

/** 욕설과 혐오 표현 감지. 형태소 분석기 등 다른 구현으로 바꿀 수 있게 분리한다. */
public interface ProfanityDetector {

    boolean detect(String text);
}
