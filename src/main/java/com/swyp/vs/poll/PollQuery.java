package com.swyp.vs.poll;

import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.poll.domain.ReasonOption;
import com.swyp.vs.poll.exception.PollErrorCode;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/** 다른 도메인이 사연을 조회하는 통로. */
public interface PollQuery {

    Optional<PollSummary> findBySlug(String slug);

    // 투표 제출 트랜잭션에서 POLL 행을 LOCK , 판결 가능 여부를 판단할 정보를 조회
    Optional<PollSummary> findBySlugForUpdate(String slug);

    // 해당 사연의 이유 선택지를 화면 표시 순서로 조회한다.
    List<ReasonOptionSummary> findReasonOptions(long pollId);

    // id 는 내부 키, publicId 는 프론트가 제출하는 식별자
    record ReasonOptionSummary(long id, String publicId, String side, String body) {

        /** "기타: 자유로운 의견" 선택지인지. 서버가 등록, 수정 때 쪽마다 붙이며, 구분 칼럼이 없어 문구로 판별한다. 기타 선택과 기타 의견 일치 검증에 쓴다. */
        public boolean isOther() {
            return ReasonOption.OTHER_BODY.equals(body);
        }
    }

    // 두 함수를 통해 ai 판결 결과를 조회한다.
    Optional<AiVerdictSummary> findReadyAiVerdict(long pollId);

    record AiVerdictSummary(int decisionValue, String body) {}

    /**사연 행을 잠그고 투표 검증과 결과 응답에 필요한 정보를 함께 조회한다.**/
    Optional<VotePoll> findForVoteSubmission(String slug);

    default VotePoll getPublicPollForVoteSubmission(String slug) {
        // POLL_NOT_FOUND 처리는 POLL 도메인이 맡는다.
        // 투표 서비스는 잠금 조회된 공개 사연을 받는다.
        return findForVoteSubmission(slug)
                .filter(poll -> "PUBLIC".equals(poll.summary().visibility()))
                .orElseThrow(() -> new BusinessException(PollErrorCode.POLL_NOT_FOUND));
    }

    VotePoll getPublicPollForVoteResult(String slug);

    /** 마감 시각이 cutoff 이하인데 아직 마감 처리하지 않은 사연 id, 마감 시각 순 */
    List<Long> findFinalizationCandidates(Instant cutoff, int limit);

    /** 주어진 사연 중 마감 시각이 cutoff 이하인 사연 id */
    List<Long> findExpiredIds(Collection<Long> pollIds, Instant cutoff);

    /** 마감 판정에 필요한 사연 상태와 READY인 AI 판결값 */
    Optional<FinalizationTarget> findFinalizationTarget(long pollId);

    /** 아직 마감 처리하지 않았을 때만 마감 시각을 남기고 영향 행 수를 반환한다. 사연 행을 잠그므로 트랜잭션의 마지막에 부른다. */
    int markFinalized(long pollId, Instant now);

    /**같은 트랜잭션에서 이미 쓰기 잠금을 획득한 사연의 다음 배심원 번호를 발급한다.*/
    long issueJurorNumberForLockedPoll(long pollId);

    /**
     * @param finalized 이미 마감 처리했는지
     * @param aiDecisionValue READY인 AI 판결이 없으면 null
     * @param authorId 글쓴이가 탈퇴했으면 null
     */
    record FinalizationTarget(
            long pollId,
            boolean isPublic,
            String category,
            boolean finalized,
            Integer aiDecisionValue,
            Long authorId) {}

    record VotePoll(PollSummary summary, String slug, String title, String category, String optionA, String optionB) {}
}
