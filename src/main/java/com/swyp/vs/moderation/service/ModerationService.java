package com.swyp.vs.moderation.service;

import com.swyp.vs.common.privacy.PiiPatterns;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 입력 검사. 검사한 문장은 저장하거나 로그에 남기지 않는다. */
@Service
@RequiredArgsConstructor
public class ModerationService {

    private final ProfanityDetector profanity;

    /** 사전 검사 API. 필드마다 욕설과 개인정보 형식을 확인한다. AI는 부르지 않는다. */
    public List<FieldResult> check(List<FieldText> texts) {
        return texts.stream()
                .map(item -> new FieldResult(
                        item.field(), profanity.detect(item.text()), PiiPatterns.containsPii(item.text())))
                .toList();
    }

    public record FieldText(String field, String text) {

        @Override
        public String toString() {
            return "FieldText[" + field + "]";
        }
    }

    public record FieldResult(String field, boolean profanityDetected, boolean privacyWarning) {}
}
