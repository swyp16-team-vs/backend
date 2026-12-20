package com.swyp.vs.activity.domain;

import com.swyp.vs.activity.ServerEventLog.OutcomeRecord;
import com.swyp.vs.activity.ServerEventLog.VoteCast;
import com.swyp.vs.activity.ServerEventLog.VoteSubmission;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * 서버 판단에 쓰는 이벤트 기록. 사연 등록(멱등 키, 요청 본문 해시)과 포인트 근거(출석, 로그인 투표, 사연 삭제)에 쓴다.
 * 본문, 자유 입력, IP, 토큰은 기록하지 않는다. 판결값 열은 아직 매핑하지 않았다.
 * 투표 이벤트는 사연이 삭제돼도 판결 뱃지를 판정할 수 있게 카테고리와 전문 읽기, 이유, 기타 의견 여부를 함께 남긴다.
 */
@Getter
@Entity
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ServerEvent {

    public static final String POLL_CREATED = "POLL_CREATED";
    public static final String ATTENDANCE = "ATTENDANCE";
    public static final String VOTE_SUBMITTED = "VOTE_SUBMITTED";
    public static final String POLL_DELETED = "POLL_DELETED";
    public static final String SHARE_INFLOW = "SHARE_INFLOW";
    public static final String POLL_VOTES_REACHED = "POLL_VOTES_REACHED";
    public static final String FIRST_VOTE_LINKED = "FIRST_VOTE_LINKED";
    public static final String VOTE_CAST = "VOTE_CAST";
    public static final String PASS = "PASS";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long memberId;

    private Long deviceId;

    private Long voteId;

    private Long pollId;

    @Column(length = 40, nullable = false, updatable = false)
    private String eventType;

    @Column(length = 191, nullable = false, updatable = false)
    private String idempotencyKey;

    @JdbcTypeCode(SqlTypes.BINARY)
    @Column(length = 32, updatable = false)
    private byte[] requestHash;

    @Column(length = 40, updatable = false)
    private String category;

    @Column(updatable = false)
    private Boolean readFull;

    @Column(updatable = false)
    private Boolean reasonSelected;

    @Column(updatable = false)
    private Boolean otherOpinion;

    @Column(length = 16, updatable = false)
    private String inputMode;

    @Column(updatable = false)
    private Boolean shareInflow;

    @Column(nullable = false, updatable = false)
    private Instant occurredAt;

    public static ServerEvent pollCreated(
            long memberId,
            Long deviceId,
            long pollId,
            String category,
            String idempotencyKey,
            byte[] requestHash,
            Instant now) {
        ServerEvent event = new ServerEvent();
        event.memberId = memberId;
        event.deviceId = deviceId;
        event.pollId = pollId;
        event.eventType = POLL_CREATED;
        event.idempotencyKey = idempotencyKey;
        event.requestHash = requestHash.clone();
        event.category = category;
        event.occurredAt = now;
        return event;
    }

    /** 출석 포인트의 근거. 멱등 키에 회원과 KST 날짜를 담아 하루 한 건만 남긴다. */
    public static ServerEvent attended(long memberId, long deviceId, LocalDate kstDate, Instant now) {
        ServerEvent event = new ServerEvent();
        event.memberId = memberId;
        event.deviceId = deviceId;
        event.eventType = ATTENDANCE;
        event.idempotencyKey = "attendance:" + memberId + ":" + kstDate;
        event.occurredAt = now;
        return event;
    }

    /** 로그인 투표의 포인트, 뱃지 근거. uk_server_event_vote_type으로 투표당 한 건만 남는다. */
    public static ServerEvent voteSubmitted(VoteSubmission vote, Instant now) {
        ServerEvent event = new ServerEvent();
        event.memberId = vote.memberId();
        event.deviceId = vote.deviceId();
        event.pollId = vote.pollId();
        event.voteId = vote.voteId();
        event.eventType = VOTE_SUBMITTED;
        event.idempotencyKey = "vote:" + vote.voteId();
        event.category = vote.category();
        event.readFull = vote.fullRead();
        event.reasonSelected = vote.reasonSelected();
        event.otherOpinion = vote.otherOpinion();
        event.occurredAt = now;
        return event;
    }

    /**
     * 출시 지표(주간 판결 수, 링크 유입 비율 등)의 근거. 보상용 VOTE_SUBMITTED는 로그인 투표와 익명 첫 판결 연결에만 생겨
     * 지표에 쓰지 않는다. uk_server_event_vote_type으로 투표당 한 건만 남는다.
     */
    public static ServerEvent voteCast(VoteCast vote, Instant now) {
        ServerEvent event = new ServerEvent();
        event.memberId = vote.memberId();
        event.deviceId = vote.deviceId();
        event.pollId = vote.pollId();
        event.voteId = vote.voteId();
        event.eventType = VOTE_CAST;
        event.idempotencyKey = "vote-cast:" + vote.voteId();
        event.category = vote.category();
        event.inputMode = vote.inputMode();
        event.shareInflow = vote.shareInflow();
        event.occurredAt = now;
        return event;
    }

    /** 패스 이벤트의 멱등 키. 기기와 사연당 한 건이다. */
    public static String passKey(long deviceId, long pollId) {
        return "pass:" + deviceId + ":" + pollId;
    }

    /** 등록 포인트 회수의 근거. 멱등 키로 사연당 한 건만 남는다. */
    public static ServerEvent pollDeleted(long memberId, long pollId, Instant now) {
        ServerEvent event = new ServerEvent();
        event.memberId = memberId;
        event.pollId = pollId;
        event.eventType = POLL_DELETED;
        event.idempotencyKey = "poll_deleted:" + pollId;
        event.occurredAt = now;
        return event;
    }

    /**
     * 마감 뱃지의 근거. 열을 추가하지 않으려고 결과마다 이벤트 타입을 따로 두며,
     * uk_server_event_vote_type이 같은 투표의 같은 결과를 한 번만 남겨 배치를 다시 돌려도 중복되지 않는다.
     */
    public static ServerEvent voteOutcome(OutcomeRecord outcome, long pollId, Instant now) {
        ServerEvent event = new ServerEvent();
        event.memberId = outcome.memberId();
        event.deviceId = outcome.deviceId();
        event.pollId = pollId;
        event.voteId = outcome.voteId();
        event.eventType = outcome.outcome().eventType();
        event.idempotencyKey =
                "finalize:" + outcome.voteId() + ":" + outcome.outcome().name();
        event.occurredAt = now;
        return event;
    }

    /** 공유 유입 포인트와 공유 메신저의 근거. 회원은 공유자다. */
    public static ServerEvent shareInflow(
            Long sharerMemberId, long voterDeviceId, long voteId, long pollId, Instant now) {
        ServerEvent event = new ServerEvent();
        event.memberId = sharerMemberId;
        event.deviceId = voterDeviceId;
        event.pollId = pollId;
        event.voteId = voteId;
        event.eventType = SHARE_INFLOW;
        event.idempotencyKey = "share_inflow:" + voteId;
        event.occurredAt = now;
        return event;
    }

    /** 사연 기준 표 달성 포인트의 근거. 멱등 키로 사연당 한 건만 남는다. */
    public static ServerEvent pollVotesReached(long authorId, long pollId, Instant now) {
        ServerEvent event = new ServerEvent();
        event.memberId = authorId;
        event.pollId = pollId;
        event.eventType = POLL_VOTES_REACHED;
        event.idempotencyKey = pollVotesReachedKey(pollId);
        event.occurredAt = now;
        return event;
    }

    public static String pollVotesReachedKey(long pollId) {
        return "poll_votes_reached:" + pollId;
    }

    /** 익명 첫 판결 연결. 멱등 키로 계정당 한 건만 남는다. */
    public static String firstVoteLinkKey(long memberId) {
        return "first_vote_link:" + memberId;
    }

    public static ServerEvent firstVoteLinked(long memberId, long voteId, long pollId, Instant now) {
        ServerEvent event = new ServerEvent();
        event.memberId = memberId;
        event.pollId = pollId;
        event.voteId = voteId;
        event.eventType = FIRST_VOTE_LINKED;
        event.idempotencyKey = firstVoteLinkKey(memberId);
        event.occurredAt = now;
        return event;
    }

    public boolean hasSameRequest(byte[] hash) {
        return Arrays.equals(requestHash, hash);
    }
}
