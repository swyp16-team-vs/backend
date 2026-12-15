package com.swyp.vs.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class PiiMaskerTest {

    @ParameterizedTest
    @CsvSource({
        "연락처는 010-1234-5678이야, 연락처는 [개인정보]이야",
        "01012345678로 걸어, [개인정보]로 걸어",
        "+82 10-1234-5678 저장, [개인정보] 저장",
        "가게는 02-123-4567, 가게는 [개인정보]",
        "주민번호 900101-1234567, 주민번호 [개인정보]",
        "메일 abc.d@example.co.kr 로, 메일 [개인정보] 로",
        "카드 1234-5678-9012-3456, 카드 [개인정보]",
        "아멕스 3782-822463-10005 입니다, 아멕스 [개인정보] 입니다",
        "아멕스 378282246310005 입니다, 아멕스 [개인정보] 입니다",
        "인터넷 전화 070-1234-5678, 인터넷 전화 [개인정보]",
        "안심번호 0507-1234-5678, 안심번호 [개인정보]"
    })
    void 개인_식별_형식을_가린다(String input, String expected) {
        assertThat(PiiMasker.mask(input)).isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"2026년 12월 14일에 만났어", "회비 30000원, 인원 12명", "3:7 정도로 생각해"})
    void 일반_숫자는_그대로_둔다(String input) {
        assertThat(PiiMasker.mask(input)).isEqualTo(input);
    }
}
