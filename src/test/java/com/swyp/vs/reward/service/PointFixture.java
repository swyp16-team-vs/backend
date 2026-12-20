package com.swyp.vs.reward.service;

import com.swyp.vs.member.MemberQuery;
import com.swyp.vs.poll.domain.AiVerdict;
import com.swyp.vs.poll.domain.Category;
import com.swyp.vs.poll.domain.JudgeType;
import com.swyp.vs.poll.domain.Poll;
import com.swyp.vs.poll.domain.PollDuration;
import com.swyp.vs.poll.domain.ReasonOption;
import com.swyp.vs.poll.domain.Side;
import com.swyp.vs.poll.repository.AiVerdictRepository;
import com.swyp.vs.poll.repository.PollRepository;
import com.swyp.vs.poll.repository.ReasonOptionRepository;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/** 포인트 테스트용 회원과 사연. 만든 데이터를 기억했다가 {@link #cleanUp()}에서 지운다. */
class PointFixture {

    record Member(long id, long deviceId) {}

    record TestPoll(long id, String slug, String reasonPublicId, String otherPublicId) {}

    private final JdbcTemplate db;
    private final TransactionTemplate tx;
    private final MemberQuery members;
    private final PollRepository polls;
    private final ReasonOptionRepository reasons;
    private final AiVerdictRepository verdicts;
    private final List<Member> created = new ArrayList<>();

    PointFixture(
            JdbcTemplate db,
            TransactionTemplate tx,
            MemberQuery members,
            PollRepository polls,
            ReasonOptionRepository reasons,
            AiVerdictRepository verdicts) {
        this.db = db;
        this.tx = tx;
        this.members = members;
        this.polls = polls;
        this.reasons = reasons;
        this.verdicts = verdicts;
    }

    Member member(boolean firstBonusEligible, Instant now) {
        String key = UUID.randomUUID().toString();
        db.update("INSERT INTO device (visitor_cookie_digest) VALUES (UNHEX(SHA2(?, 256)))", key);
        long deviceId = db.queryForObject(
                "SELECT id FROM device WHERE visitor_cookie_digest = UNHEX(SHA2(?, 256))", Long.class, key);
        long memberId = members.registerKakaoMember(
                        key,
                        deviceId,
                        Map.of(
                                MemberQuery.AgreementType.MINIMUM_AGE, "v1",
                                MemberQuery.AgreementType.TERMS, "v1",
                                MemberQuery.AgreementType.PRIVACY, "v1"),
                        now,
                        firstBonusEligible,
                        1)
                .id();
        Member member = new Member(memberId, deviceId);
        created.add(member);
        return member;
    }

    /** 일주일 기한의 양자택일 사연. 포인트 없이 저장소로 바로 만든다. */
    TestPoll poll(Member author, Instant createdAt) {
        return poll(author, createdAt, Category.DAILY);
    }

    TestPoll poll(Member author, Instant createdAt, Category category) {
        return poll(author, createdAt, category, JudgeType.BINARY);
    }

    TestPoll poll(Member author, Instant createdAt, Category category, JudgeType judgeType) {
        return tx.execute(status -> {
            Poll poll = polls.save(Poll.create(
                    author.id(),
                    author.deviceId(),
                    "점심 메뉴",
                    category,
                    judgeType,
                    "짜장면",
                    "짬뽕",
                    "",
                    PollDuration.WEEK_1,
                    createdAt));
            Side side = judgeType == JudgeType.SCALE ? Side.COMMON : Side.A;
            String reason = reasons.save(ReasonOption.create(poll, side, "든든해요", false, 1))
                    .getPublicId();
            String other = reasons.save(ReasonOption.create(poll, side, ReasonOption.OTHER_BODY, false, 2))
                    .getPublicId();
            verdicts.save(AiVerdict.pending(poll, createdAt));
            return new TestPoll(poll.getId(), poll.getSlug(), reason, other);
        });
    }

    int points(long memberId) {
        return db.queryForObject(
                "SELECT COALESCE(SUM(delta), 0) FROM point WHERE member_id = ?", Integer.class, memberId);
    }

    int points(long memberId, String action) {
        return db.queryForObject(
                "SELECT COALESCE(SUM(delta), 0) FROM point WHERE member_id = ? AND action_type = ?",
                Integer.class,
                memberId,
                action);
    }

    int rows(long memberId, String action) {
        return db.queryForObject(
                "SELECT COUNT(*) FROM point WHERE member_id = ? AND action_type = ?", Integer.class, memberId, action);
    }

    /**
     * 앞서 한 로그인 투표를 이벤트로만 남긴다. 판결 뱃지는 이벤트로 세므로 임계값 직전 상태를 빠르게 만든다.
     */
    void priorVotes(
            Member voter, int count, String category, boolean fullRead, boolean reason, boolean opinion, Instant at) {
        for (int i = 0; i < count; i++) {
            db.update(
                    """
                    INSERT INTO server_event (member_id, event_type, idempotency_key, category,
                                              read_full, reason_selected, other_opinion, occurred_at)
                    VALUES (?, 'VOTE_SUBMITTED', ?, ?, ?, ?, ?, ?)
                    """,
                    voter.id(),
                    "test-vote:" + UUID.randomUUID(),
                    category,
                    fullRead,
                    reason,
                    opinion,
                    LocalDateTime.ofInstant(at, ZoneOffset.UTC));
        }
    }

    /** 회원 없는 기기 */
    long device() {
        String key = UUID.randomUUID().toString();
        db.update("INSERT INTO device (visitor_cookie_digest) VALUES (UNHEX(SHA2(?, 256)))", key);
        return db.queryForObject(
                "SELECT id FROM device WHERE visitor_cookie_digest = UNHEX(SHA2(?, 256))", Long.class, key);
    }

    /** 포인트, 이벤트 없이 투표 행만 넣고 id를 반환한다. */
    long insertVote(long pollId, Long memberId, long deviceId, int decisionValue, Instant at) {
        db.update(
                "INSERT INTO vote (member_id, device_id, poll_id, decision_value, input_mode, created_at)"
                        + " VALUES (?, ?, ?, ?, 'BUTTON', ?)",
                memberId,
                deviceId,
                pollId,
                decisionValue,
                LocalDateTime.ofInstant(at, ZoneOffset.UTC));
        return db.queryForObject(
                "SELECT id FROM vote WHERE poll_id = ? AND device_id = ?", Long.class, pollId, deviceId);
    }

    void readyAi(long pollId, int decisionValue) {
        db.update("""
                UPDATE ai_verdict SET status = 'READY', decision_value = ?, body = '판결', model = 'test',
                       prompt_version = 'v1', generated_at = requested_at
                WHERE poll_id = ?
                """, decisionValue, pollId);
    }

    /** 공유 토큰을 만들고 반환한다. */
    String shareLink(long pollId, Long sharerMemberId, long sharerDeviceId) {
        String token = UUID.randomUUID().toString().replace("-", "");
        db.update(
                "INSERT INTO share_link (poll_id, sharer_device_id, sharer_member_id, token) VALUES (?, ?, ?, ?)",
                pollId,
                sharerDeviceId,
                sharerMemberId,
                token);
        return token;
    }

    /** 앞선 서버 이벤트(마감 결과, 공유 유입 등)를 회원에게 직접 남긴다. 임계값 직전 상태를 빠르게 만든다. */
    void priorEvents(long memberId, String eventType, int count) {
        for (int i = 0; i < count; i++) {
            db.update(
                    "INSERT INTO server_event (member_id, event_type, idempotency_key) VALUES (?, ?, ?)",
                    memberId,
                    eventType,
                    "test-event:" + UUID.randomUUID());
        }
    }

    int events(long memberId, String eventType) {
        return db.queryForObject(
                "SELECT COUNT(*) FROM server_event WHERE member_id = ? AND event_type = ?",
                Integer.class,
                memberId,
                eventType);
    }

    List<Long> badges(long memberId) {
        return db.queryForList(
                "SELECT badge_id FROM member_badge WHERE member_id = ? ORDER BY badge_id", Long.class, memberId);
    }

    int level(long memberId) {
        return members.getLevelNumber(memberId);
    }

    /** 피드 같은 전역 조회 테스트에 섞이지 않게 사연만 지운다(투표는 연쇄 삭제). 회원과 포인트는 다른 회원과 겹치지 않아 남겨 둔다. */
    void cleanUp() {
        for (Member member : created) {
            db.update("DELETE FROM poll WHERE author_id = ?", member.id());
        }
        created.clear();
    }
}
