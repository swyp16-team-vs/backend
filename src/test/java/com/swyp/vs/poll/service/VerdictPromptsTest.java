package com.swyp.vs.poll.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.swyp.vs.ai.AiPrompt;
import com.swyp.vs.poll.domain.JudgeType;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

class VerdictPromptsTest {

    private static final ObjectMapper MAPPER = JsonMapper.shared();

    @Test
    void 판결_방식마다_마지막_줄에_쓸_내용을_다르게_지시한다() {
        assertThat(prompt(JudgeType.BINARY).instructions())
                .contains("반대편이 이 사연에서 부족하거나 불리한 점")
                .doesNotContain("0부터 10까지");
        assertThat(prompt(JudgeType.SCALE).instructions())
                .contains("그만큼 인정할 만한 사정", "전혀 인정하기 어려운 까닭", "무게가 비슷한 까닭")
                .contains("그나마 나은 쪽에 높은 점수")
                .doesNotContain("반대편이 이 사연에서 부족하거나 불리한 점");
    }

    @Test
    void 판결값을_먼저_쓰고_판결문을_쓰게_한다() {
        var properties = (Map<?, ?>) prompt(JudgeType.SCALE).schema().get("properties");

        assertThat(properties.keySet().stream().map(Object::toString)).containsExactly("decision", "summary");
    }

    private static AiPrompt prompt(JudgeType judgeType) {
        return VerdictPrompts.of(new VerdictJob(1L, 1, false, judgeType, "제목", "가", "나", ""), MAPPER);
    }
}
