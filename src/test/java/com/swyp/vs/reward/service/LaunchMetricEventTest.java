package com.swyp.vs.reward.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.swyp.vs.TestcontainersConfiguration;
import com.swyp.vs.auth.FirstVoteCredit;
import com.swyp.vs.common.auth.AuthenticatedMember;
import com.swyp.vs.member.MemberQuery;
import com.swyp.vs.poll.repository.AiVerdictRepository;
import com.swyp.vs.poll.repository.PollRepository;
import com.swyp.vs.poll.repository.ReasonOptionRepository;
import com.swyp.vs.reward.service.MutableClockConfig.MutableClock;
import com.swyp.vs.reward.service.PointFixture.Member;
import com.swyp.vs.reward.service.PointFixture.TestPoll;
import com.swyp.vs.vote.domain.InputMode;
import com.swyp.vs.vote.dto.request.SubmitVoteRequest;
import com.swyp.vs.vote.service.PollPassService;
import com.swyp.vs.vote.service.VoteSubmissionService;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/** 출시 지표용 VOTE_CAST, PASS 이벤트. 보상 픽스처를 재사용하려고 이 패키지에 둔다. */
@Import({TestcontainersConfiguration.class, MutableClockConfig.class})
@SpringBootTest
class LaunchMetricEventTest {

    private static final Instant NOW = LocalDate.of(2026, 12, 18)
            .atTime(9, 0)
            .atZone(ZoneId.of("Asia/Seoul"))
            .toInstant();

    @Autowired
    VoteSubmissionService votes;

    @Autowired
    PollPassService passes;

    @Autowired
    FirstVoteCredit credit;

    @Autowired
    MutableClock clock;

    @Autowired
    JdbcTemplate db;

    @Autowired
    TransactionTemplate tx;

    @Autowired
    MemberQuery members;

    @Autowired
    PollRepository polls;

    @Autowired
    ReasonOptionRepository reasons;

    @Autowired
    AiVerdictRepository verdicts;

    PointFixture fixture;
    Member author;
    TestPoll poll;

    @BeforeEach
    void setUp() {
        fixture = new PointFixture(db, tx, members, polls, reasons, verdicts);
        clock.set(NOW);
        author = fixture.member(true, NOW);
        poll = fixture.poll(author, NOW.minus(Duration.ofHours(1)));
    }

    @AfterEach
    void tearDown() {
        fixture.cleanUp();
    }

    private static SubmitVoteRequest request(InputMode mode, String ref) {
        return new SubmitVoteRequest(mode, "A", null, List.of(), null, false, ref);
    }

    private List<Map<String, Object>> voteCasts() {
        return db.queryForList("""
                SELECT member_id, device_id, input_mode, share_inflow, category
                FROM server_event WHERE event_type = 'VOTE_CAST' AND poll_id = ?
                ORDER BY id
                """, poll.id());
    }

    @Test
    void 비로그인_투표도_VOTE_CAST를_한_건_남기고_조작_수단을_기록한다() {
        long device = fixture.device();

        votes.submit(poll.slug(), null, device, request(InputMode.SWIPE, null));

        assertThat(voteCasts())
                .singleElement()
                .satisfies(row -> assertThat(row)
                        .containsEntry("member_id", null)
                        .containsEntry("device_id", device)
                        .containsEntry("input_mode", "SWIPE")
                        .containsEntry("share_inflow", false)
                        .containsEntry("category", "DAILY"));
    }

    @Test
    void 공유_링크_유입은_true이고_공유자_본인_투표는_false다() {
        Member sharer = fixture.member(true, NOW);
        String token = fixture.shareLink(poll.id(), sharer.id(), sharer.deviceId());
        long visitor = fixture.device();

        votes.submit(poll.slug(), null, visitor, request(InputMode.BUTTON, token));
        votes.submit(
                poll.slug(),
                new AuthenticatedMember(sharer.id(), sharer.deviceId()),
                sharer.deviceId(),
                request(InputMode.BUTTON, token));

        assertThat(voteCasts())
                .extracting(row -> row.get("member_id"), row -> row.get("share_inflow"))
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(null, true),
                        org.assertj.core.groups.Tuple.tuple(sharer.id(), false));
    }

    @Test
    void 익명_첫_판결을_계정에_연결해도_VOTE_CAST는_한_건이다() {
        Member member = fixture.member(true, NOW);
        votes.submit(poll.slug(), null, member.deviceId(), request(InputMode.BUTTON, null));

        clock.set(NOW.plus(Duration.ofMinutes(10)));
        credit.linkEligibleVote(member.id(), member.deviceId(), NOW.plus(Duration.ofMinutes(10)));

        assertThat(fixture.events(member.id(), "VOTE_SUBMITTED")).isEqualTo(1);
        assertThat(voteCasts()).hasSize(1);
    }

    @Test
    void 같은_기기가_같은_사연을_다시_패스해도_PASS는_한_건이다() {
        long device = fixture.device();

        passes.pass(poll.slug(), null, device);
        clock.set(NOW.plus(Duration.ofMinutes(5)));
        passes.pass(poll.slug(), null, device);

        assertThat(db.queryForList(
                        "SELECT category FROM server_event WHERE event_type = 'PASS' AND poll_id = ? AND device_id = ?",
                        String.class,
                        poll.id(),
                        device))
                .containsExactly("DAILY");
    }

    /** 회원 FK를 검사하지 않아야 사연을 잠근 패스가 회원을 먼저 잠그는 투표와 교착하지 않는다. */
    @Test
    void 로그인_패스도_PASS에_회원을_남기지_않는다() {
        Member member = fixture.member(true, NOW);

        passes.pass(poll.slug(), member.id(), member.deviceId());

        assertThat(db.queryForList(
                        "SELECT member_id FROM server_event WHERE event_type = 'PASS' AND poll_id = ? AND device_id = ?",
                        Long.class,
                        poll.id(),
                        member.deviceId()))
                .containsExactly((Long) null);
    }
}
