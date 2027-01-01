package com.swyp.vs.moderation.service;

import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.common.exception.ValidationError;
import com.swyp.vs.common.privacy.PiiPatterns;
import com.swyp.vs.moderation.ModerationQuery;
import com.swyp.vs.moderation.domain.Review;
import com.swyp.vs.moderation.domain.ReviewQueued;
import com.swyp.vs.moderation.domain.ReviewTargetType;
import com.swyp.vs.moderation.exception.ModerationErrorCode;
import com.swyp.vs.moderation.repository.ReviewRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 입력 검사. 검사한 문장은 저장하거나 로그에 남기지 않는다. AI를 부르는 검사는 트랜잭션 안에서 부르면 바로 실패한다. */
@Service
@RequiredArgsConstructor
public class ModerationService implements ModerationQuery {

    private static final String PROFANITY_MESSAGE = "욕설이나 혐오 표현이 들어 있어요";

    private final ProfanityDetector profanity;
    private final MeaninglessContentChecker meaningless;
    private final ReviewRepository reviews;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    /** 사전 검사 API. 필드마다 욕설과 개인정보 형식을 확인한다. AI는 부르지 않는다. */
    public List<FieldResult> check(List<FieldText> texts) {
        return texts.stream()
                .map(item -> new FieldResult(
                        item.field(), profanity.detect(item.text()), PiiPatterns.containsPii(item.text())))
                .toList();
    }

    @Override
    @Transactional(propagation = Propagation.NEVER)
    public RegistrationCheck checkForRegistration(long memberId, StoryText story, List<String> reasonBodies) {
        Map<String, String> fields = fields(story, reasonBodies);
        requireNoProfanity(fields);
        return checkMeaning(memberId, story, fields.values().stream().anyMatch(PiiPatterns::containsPii));
    }

    @Override
    @Transactional(propagation = Propagation.NEVER)
    public RegistrationCheck checkForEdit(
            long memberId, StoryText changed, StoryText edited, List<String> reasonBodies) {
        Map<String, String> fields = fields(changed, reasonBodies);
        requireNoProfanity(fields);
        boolean privacyWarning = fields.values().stream().anyMatch(PiiPatterns::containsPii);
        boolean storyChanged = changed.title() != null
                || changed.optionA() != null
                || changed.optionB() != null
                || changed.body() != null;
        return storyChanged
                ? checkMeaning(memberId, edited, privacyWarning)
                : new RegistrationCheck(privacyWarning, null);
    }

    private void requireNoProfanity(Map<String, String> fields) {
        List<ValidationError> profane = new ArrayList<>();
        fields.forEach((field, text) -> {
            if (profanity.detect(text)) {
                profane.add(new ValidationError(field, PROFANITY_MESSAGE));
            }
        });
        if (!profane.isEmpty()) {
            throw new BusinessException(ModerationErrorCode.MODERATION_PROFANITY_DETECTED, profane);
        }
    }

    private RegistrationCheck checkMeaning(long memberId, StoryText story, boolean privacyWarning) {
        return switch (meaningless.check(memberId, story)) {
            case MEANINGLESS -> throw new BusinessException(ModerationErrorCode.MODERATION_MEANINGLESS_CONTENT);
            case MEANINGFUL -> new RegistrationCheck(privacyWarning, null);
            case LIMIT_EXCEEDED -> new RegistrationCheck(privacyWarning, ReviewReason.AI_LIMIT_EXCEEDED);
            case FAILED -> new RegistrationCheck(privacyWarning, ReviewReason.AI_FAILED);
        };
    }

    @Override
    public boolean hasPrivacyPattern(StoryText story, List<String> reasonBodies) {
        return fields(story, reasonBodies).values().stream().anyMatch(PiiPatterns::containsPii);
    }

    @Override
    public boolean containsProfanity(String text) {
        return profanity.detect(text);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void queueForReview(long pollId, String slug, ReviewReason reason) {
        // 신고로 만든 결정 전 검토가 있으면 그 검토를 함께 쓴다. 알림은 사유가 다르므로 그대로 보낸다.
        openReviewIfAbsent(ReviewTarget.POLL, pollId);
        events.publishEvent(new ReviewQueued(slug, reason.description()));
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean openReviewIfAbsent(ReviewTarget target, long targetId) {
        ReviewTargetType type = ReviewTargetType.valueOf(target.name());
        if (reviews.existsByTargetTypeAndTargetIdAndDecidedAtIsNull(type, targetId)) {
            return false;
        }
        reviews.save(Review.queue(type, targetId, clock.instant()));
        return true;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Instant> findLastDecidedAt(ReviewTarget target, long targetId) {
        return reviews.findLastDecidedAt(ReviewTargetType.valueOf(target.name()), targetId);
    }

    @Override
    public int purgeDecidedReviews(Instant cutoff, int limit) {
        List<Long> ids = reviews.findIdsDecidedUntil(cutoff, Limit.of(limit));
        if (!ids.isEmpty()) {
            reviews.deleteAllByIdInBatch(ids);
        }
        return ids.size();
    }

    /** null인 항목은 검사 대상이 아니다. */
    private static Map<String, String> fields(StoryText story, List<String> reasonBodies) {
        Map<String, String> fields = new LinkedHashMap<>();
        putIfPresent(fields, "title", story.title());
        putIfPresent(fields, "optionA", story.optionA());
        putIfPresent(fields, "optionB", story.optionB());
        putIfPresent(fields, "body", story.body());
        for (int i = 0; i < reasonBodies.size(); i++) {
            fields.put("reasonOptions[" + i + "].body", reasonBodies.get(i));
        }
        return fields;
    }

    private static void putIfPresent(Map<String, String> fields, String field, String text) {
        if (text != null) {
            fields.put(field, text);
        }
    }

    public record FieldText(String field, String text) {

        @Override
        public String toString() {
            return "FieldText[" + field + "]";
        }
    }

    public record FieldResult(String field, boolean profanityDetected, boolean privacyWarning) {}
}
