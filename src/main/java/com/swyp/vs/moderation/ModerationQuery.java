package com.swyp.vs.moderation;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** 다른 도메인이 입력 검사와 검토 대상 기록을 요청하는 통로 */
public interface ModerationQuery {

    /**
     * 사연 등록 전 검사. 욕설과 혐오 표현, 의미 없는 내용이면 {@code BusinessException}을 던진다.
     * AI 검사가 실패하거나 하루 상한을 넘으면 통과시키고 사유를 돌려준다. 외부 AI를 호출하므로 트랜잭션 밖에서 부른다.
     *
     * @param reasonBodies 글쓴이가 확정한 이유 선택지 문구 (순서가 오류 필드 이름에 쓰인다)
     */
    RegistrationCheck checkForRegistration(long memberId, StoryText story, List<String> reasonBodies);

    /**
     * 사연 수정 전 검사. 욕설과 개인정보 형식은 바뀐 문구와 보낸 이유 선택지만 확인한다.
     * 사연 문구가 하나라도 바뀌었으면 수정 후 사연 전체로 의미 없는 내용 AI 검사를 한다. 거절과 통과 규칙은 등록과 같고, 트랜잭션 밖에서 부르는 것도 같다.
     *
     * @param changed 바뀐 사연 문구. 바뀌지 않은 항목은 null
     * @param edited 수정 후 사연 전체
     * @param reasonBodies 보낸 이유 선택지 문구. 보내지 않았으면 빈 목록
     */
    RegistrationCheck checkForEdit(long memberId, StoryText changed, StoryText edited, List<String> reasonBodies);

    /** 개인정보 형식이 있는지 로컬에서만 확인한다. AI를 부르지 않는다. */
    boolean hasPrivacyPattern(StoryText story, List<String> reasonBodies);

    /** 기타 의견처럼 짧은 입력에 욕설이나 혐오 표현이 있는지 로컬에서만 확인한다. AI를 부르지 않는다. */
    boolean containsProfanity(String text);

    /** 운영자 검토 대상으로 기록한다. 커밋 뒤 알림을 보낸다. 호출하는 쪽의 트랜잭션에 참여한다. */
    void queueForReview(long pollId, String slug, ReviewReason reason);

    /**
     * 결정 전 검토가 없으면 새로 만든다. 알림은 보내지 않는다. 호출하는 쪽의 트랜잭션에 참여한다.
     * 확인과 생성 사이에 끼어들지 않도록 대상 행을 잠근 트랜잭션 안에서 부른다.
     *
     * @return 새로 만들었으면 true
     */
    boolean openReviewIfAbsent(ReviewTarget target, long targetId);

    /** 대상에 대한 마지막 운영자 결정 시각. 결정한 적이 없으면 빈 값이다. */
    Optional<Instant> findLastDecidedAt(ReviewTarget target, long targetId);

    /**
     * cutoff까지 결정된 검토를 limit건까지 지운다. 결정 전 검토는 남긴다.
     *
     * @return 지울 대상으로 찾은 건수. limit보다 작으면 남은 대상이 없다
     */
    int purgeDecidedReviews(Instant cutoff, int limit);

    enum ReviewTarget {
        POLL,
        OPINION
    }

    enum ReviewReason {
        AI_FAILED("AI 검사 실패 또는 시간 초과"),
        AI_LIMIT_EXCEEDED("AI 검사 하루 상한 초과");

        private final String description;

        ReviewReason(String description) {
            this.description = description;
        }

        public String description() {
            return description;
        }
    }

    /** 본문이 로그에 남지 않도록 toString을 가린다. */
    record StoryText(String title, String optionA, String optionB, String body) {

        @Override
        public String toString() {
            return "StoryText[]";
        }
    }

    /** @param reviewReason 검토 대상으로 기록해야 하면 사유, 아니면 null */
    record RegistrationCheck(boolean privacyWarning, ReviewReason reviewReason) {}
}
