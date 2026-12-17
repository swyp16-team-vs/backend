package com.swyp.vs.moderation.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class DictionaryProfanityDetectorTest {

    private final DictionaryProfanityDetector detector = new DictionaryProfanityDetector();

    @ParameterizedTest
    @ValueSource(
            strings = {
                "너 진짜 병신 같아",
                "시 발 왜 이래",
                "시.발 진짜",
                "ㅅㅂ 뭐야",
                "ㅂㅅ이냐",
                "개새끼가 거짓말했어",
                "SIBAL 말고 씨 발",
                "이 맘충들이",
                "시발 점심 뭐 먹지",
                "병신 년아",
                "병신년아",
                "시발점 말고 시발 진짜",
                "다시 발송 시 발",
            })
    void 욕설과_혐오_표현은_변형해_써도_감지한다(String text) {
        assertThat(detector.detect(text)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "오늘 점심 뭐 먹을까요?",
                "짜장면 vs 짬뽕",
                "새끼 고양이를 입양할까요",
                "고기를 씹다가 이가 아팠어요",
                "책을 보지 않고 잤어요",
                "시발점에서 출발할까요",
                "시발역 근처 카페",
                "다시 발송해 주세요",
                "혹시 발생할 문제",
                "3시 발표",
                "",
            })
    void 일상어는_감지하지_않는다(String text) {
        assertThat(detector.detect(text)).isFalse();
    }

    @Test
    void 정규화는_공백_기호_숫자를_지우고_소문자로_바꾼다() {
        assertThat(DictionaryProfanityDetector.normalize("A b-1.C"))
                .isEqualTo(DictionaryProfanityDetector.normalize("abc"));
    }
}
