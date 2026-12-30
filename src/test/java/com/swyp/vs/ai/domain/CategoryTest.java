package com.swyp.vs.ai.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class CategoryTest {

    /** 한쪽에만 추가하면 그 카테고리의 AI 생성 요청이 400으로 실패한다. */
    @Test
    void 사연의_카테고리와_값이_같다() {
        assertThat(Stream.of(Category.values()).map(Enum::name))
                .containsExactlyElementsOf(Stream.of(com.swyp.vs.poll.domain.Category.values())
                        .map(Enum::name)
                        .toList());
    }
}
