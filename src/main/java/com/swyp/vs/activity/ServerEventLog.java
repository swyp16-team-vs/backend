package com.swyp.vs.activity;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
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

    /** 사연 삭제를 기록하고 이벤트 id를 반환한다. 호출하는 쪽의 트랜잭션에 참여한다. */
    long recordPollDeleted(long memberId, long pollId, Instant now);

    /** 회원이 등록한 사연 수. 삭제한 사연도 센다. */
    long countPollCreated(long memberId);

    /** 회원의 로그인 투표 집계. {@code category}는 이번 투표의 카테고리, 새벽은 KST 0시부터 {@code dawnEndHour}시 전까지다. */
    VoteStats voteStats(long memberId, String category, int dawnEndHour);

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
     * @param sameCategory 이번 투표와 같은 카테고리의 투표 수
     * @param categories 투표한 서로 다른 카테고리 수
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
