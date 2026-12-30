package com.swyp.vs.activity;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/** 서버 이벤트 기록의 공개 통로. 원본과 같은 트랜잭션에 남기고, 본문, 자유 입력, IP, 토큰은 기록하지 않는다. */
public interface ServerEventLog {

    /** 멱등 키로 이미 기록된 사연 등록 이벤트를 찾는다. */
    Optional<RecordedPollCreation> findPollCreation(String idempotencyKey);

    /** 사연 등록을 기록하고 이벤트 id를 반환한다. 호출하는 쪽의 트랜잭션에 참여한다. 같은 멱등 키가 이미 있으면 UNIQUE 위반이 난다. */
    long recordPollCreated(
            long memberId,
            Long deviceId,
            long pollId,
            String category,
            String idempotencyKey,
            byte[] requestHash,
            Instant now);

    /** 출석을 기록하고 이벤트 id를 반환한다. 호출하는 쪽의 트랜잭션에 참여한다. */
    long recordAttendance(long memberId, long deviceId, LocalDate kstDate, Instant now);

    /** 로그인 투표를 기록하고 이벤트 id를 반환한다. 호출하는 쪽의 트랜잭션에 참여한다. */
    long recordVoteSubmitted(VoteSubmission vote, Instant now);

    /** 로그인 여부와 관계없이 투표마다 지표용 이벤트를 한 건 기록한다. 호출하는 쪽의 트랜잭션에 참여한다. */
    void recordVoteCast(VoteCast vote, Instant now);

    /**
     * 패스를 기기와 사연당 한 건 기록한다. 이미 있으면 아무것도 하지 않는다. 호출하는 쪽의 트랜잭션에 참여한다.
     * 회원은 남기지 않는다. 사연을 잠근 채 회원 FK를 검사하면 회원을 먼저 잠그는 투표와 교착할 수 있다.
     */
    void recordPass(long deviceId, long pollId, String category, Instant now);

    /** 사연 삭제를 기록하고 이벤트 id를 반환한다. 호출하는 쪽의 트랜잭션에 참여한다. */
    long recordPollDeleted(long memberId, long pollId, Instant now);

    /** 회원이 등록한 사연 수. 삭제한 사연도 센다. */
    long countPollCreated(long memberId);

    /** 회원의 로그인 투표 집계. {@code category}는 이번 투표의 카테고리, 새벽은 KST 0시부터 {@code dawnEndHour}시 전까지다. */
    VoteStats voteStats(long memberId, String category, int dawnEndHour);

    /** 마감한 사연의 투표별 결과를 기록한다. 익명 투표는 회원 없이 남긴다. 호출하는 쪽의 트랜잭션에 참여한다. */
    void recordVoteOutcomes(long pollId, List<OutcomeRecord> outcomes, Instant now);

    /** 익명 투표가 계정에 연결되면 그 투표의 마감 결과 행에 회원을 채운다. 호출하는 쪽의 트랜잭션에 참여한다. */
    void assignOutcomeMember(long voteId, long memberId);

    /** 회원의 마감 결과 집계 */
    OutcomeStats outcomeStats(long memberId);

    /**
     * 공유 링크 유입 투표를 기록하고 이벤트 id를 반환한다. 회원은 공유자이며, 익명 공유자면 null이다.
     * 호출하는 쪽의 트랜잭션에 참여한다.
     */
    long recordShareInflow(Long sharerMemberId, long voterDeviceId, long voteId, long pollId, Instant now);

    /** 공유자 링크로 들어온 투표 수 */
    long countShareInflow(long sharerMemberId);

    /** 사연이 처음 기준 표에 닿았음을 기록하고 이벤트 id를 반환한다. 이미 있으면 비어 있다. 사연 잠금 아래에서 부른다. */
    Optional<Long> recordPollVotesReached(long authorId, long pollId, Instant now);

    /** 익명 첫 판결의 계정 연결을 기록한다. 계정당 한 건이며, 이미 있으면 UNIQUE 위반이 난다. 호출하는 쪽의 트랜잭션에 참여한다. */
    void recordFirstVoteLinked(long memberId, long voteId, long pollId, Instant now);

    /** 회원이 익명 첫 판결 연결을 이미 받았는지. 연결한 사연이 지워져 투표 id가 비어도 참이다. */
    boolean hasLinkedVote(long memberId);

    /** 회원에게 연결된 익명 첫 판결의 투표 id */
    Optional<Long> findLinkedVoteId(long memberId);

    /** 마감 결과 종류. 이벤트 타입은 FINALIZED_ 접두어를 붙인다. */
    enum VoteOutcome {
        MAJORITY,
        MINORITY,
        TIE,
        AI_AGREE,
        AI_DISAGREE;

        public String eventType() {
            return "FINALIZED_" + name();
        }
    }

    /** @param memberId 익명 투표면 null */
    record OutcomeRecord(long voteId, Long memberId, long deviceId, VoteOutcome outcome) {}

    record OutcomeStats(long majority, long minority, long tie, long aiAgree, long aiDisagree) {}

    /** @param category 사연 카테고리 (FRIEND, LOVE 등) */
    record VoteSubmission(
            long memberId,
            long deviceId,
            long pollId,
            long voteId,
            String category,
            boolean fullRead,
            boolean reasonSelected,
            boolean otherOpinion) {}

    /**
     * @param memberId 비로그인 투표면 null
     * @param inputMode 조작 수단 (SWIPE, BUTTON 등)
     * @param shareInflow 공유 링크로 들어온 투표인지. 공유자 본인 투표는 false
     */
    record VoteCast(
            Long memberId,
            long deviceId,
            long pollId,
            long voteId,
            String category,
            String inputMode,
            boolean shareInflow) {}

    /**
     * @param sameCategory 이번 투표와 같은 카테고리의 투표 수
     * @param categories 투표한 서로 다른 카테고리 수. 올라운더 판정용이라 기타(ETC)는 세지 않는다
     * @param dawn KST 새벽에 한 투표 수
     */
    record VoteStats(
            long total,
            long fullRead,
            long reasonSelected,
            long otherOpinion,
            long sameCategory,
            long categories,
            long dawn) {}

    /** @param pollId 사연이 삭제돼 연결이 끊겼으면 null */
    record RecordedPollCreation(Long pollId, byte[] requestHash) {

        public boolean hasSameRequest(byte[] hash) {
            return Arrays.equals(requestHash, hash);
        }
    }
}
