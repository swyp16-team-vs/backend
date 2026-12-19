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
        return tx.execute(status -> {
            Poll poll = polls.save(Poll.create(
                    author.id(),
                    author.deviceId(),
                    "점심 메뉴",
                    category,
                    JudgeType.BINARY,
                    "짜장면",
                    "짬뽕",
                    "",
                    PollDuration.WEEK_1,
                    createdAt));
            String reason = reasons.save(ReasonOption.create(poll, Side.A, "든든해요", false, 1))
                    .getPublicId();
            String other = reasons.save(ReasonOption.create(poll, Side.A, ReasonOption.OTHER_BODY, false, 2))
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
