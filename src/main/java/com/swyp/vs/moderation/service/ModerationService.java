package com.swyp.vs.moderation.service;

import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.common.exception.ValidationError;
import com.swyp.vs.common.privacy.PiiPatterns;
import com.swyp.vs.moderation.ModerationQuery;
import com.swyp.vs.moderation.exception.ModerationErrorCode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 입력 검사. 검사한 문장은 저장하거나 로그에 남기지 않는다. */
@Service
@RequiredArgsConstructor
public class ModerationService implements ModerationQuery {

    private static final String PROFANITY_MESSAGE = "욕설이나 혐오 표현이 들어 있어요";

    private final ProfanityDetector profanity;

    /** 사전 검사 API. 필드마다 욕설과 개인정보 형식을 확인한다. AI는 부르지 않는다. */
    public List<FieldResult> check(List<FieldText> texts) {
        return texts.stream()
                .map(item -> new FieldResult(
                        item.field(), profanity.detect(item.text()), PiiPatterns.containsPii(item.text())))
                .toList();
    }

    @Override
    public RegistrationCheck checkForRegistration(StoryText story, List<String> reasonBodies) {
        List<ValidationError> profane = new ArrayList<>();
        fields(story, reasonBodies).forEach((field, text) -> {
            if (profanity.detect(text)) {
                profane.add(new ValidationError(field, PROFANITY_MESSAGE));
            }
        });
        if (!profane.isEmpty()) {
            throw new BusinessException(ModerationErrorCode.MODERATION_PROFANITY_DETECTED, profane);
        }

        return new RegistrationCheck(hasPrivacyPattern(story, reasonBodies));
    }

    private static boolean hasPrivacyPattern(StoryText story, List<String> reasonBodies) {
        return fields(story, reasonBodies).values().stream().anyMatch(PiiPatterns::containsPii);
    }

    private static Map<String, String> fields(StoryText story, List<String> reasonBodies) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("title", story.title());
        fields.put("optionA", story.optionA());
        fields.put("optionB", story.optionB());
        fields.put("body", story.body());
        for (int i = 0; i < reasonBodies.size(); i++) {
            fields.put("reasonOptions[" + i + "].body", reasonBodies.get(i));
        }
        return fields;
    }

    public record FieldText(String field, String text) {

        @Override
        public String toString() {
            return "FieldText[" + field + "]";
        }
    }

    public record FieldResult(String field, boolean profanityDetected, boolean privacyWarning) {}
}
