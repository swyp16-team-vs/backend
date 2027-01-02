package com.swyp.vs.vote.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.swyp.vs.TestcontainersConfiguration;
import com.swyp.vs.ai.service.AiMemberFixture;
import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.moderation.service.ModerationService;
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
import com.swyp.vs.vote.domain.InputMode;
import com.swyp.vs.vote.dto.request.SubmitVoteRequest;
import com.swyp.vs.vote.exception.VoteErrorCode;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

/** 기타 의견 텍스트 검사와 저장. 검사기는 구현체째 바꿔 욕설 여부를 정한다. */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class VoteOtherOpinionTest {

    private static final String OPINION = "A 쪽이 조금 더 현실적이라고 생각해요.";

    @Autowired
    private VoteSubmissionService service;

    @Autowired
    private PollRepository polls;

    @Autowired
    private ReasonOptionRepository reasons;

    @Autowired
    private AiVerdictRepository verdicts;

    @Autowired
    private TransactionTemplate transactions;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private VoteResultQueryService resultQuery;

    @Autowired
    private OtherOpinionQueryService opinionQuery;

    @MockitoBean
    private ModerationService moderation;

    private long pollId;
    private String slug;
    private String otherPublicId;
    private long voter;

    @BeforeEach
    void setUp() {
        AiMemberFixture.create(jdbc);
        transactions.executeWithoutResult(status -> {
            Poll poll = polls.save(Poll.create(
                    AiMemberFixture.ID,
                    null,
                    "점심 메뉴",
                    Category.DAILY,
                    JudgeType.BINARY,
                    "짜장면",
                    "짬뽕",
                    "",
                    PollDuration.HOURS_24,
                    Instant.now().minus(Duration.ofHours(1))));
            reasons.save(ReasonOption.create(poll, Side.A, "든든해요", false, 1));
            otherPublicId = reasons.save(ReasonOption.create(poll, Side.A, ReasonOption.OTHER_BODY, false, 2))
                    .getPublicId();
            verdicts.save(AiVerdict.pending(poll, poll.getCreatedAt()));
            pollId = poll.getId();
            slug = poll.getSlug();
        });
        voter = insertDevice();
    }

    @AfterEach
    void tearDown() {
        // 투표와 기타 의견은 사연 삭제를 따라 지워진다. 투표가 기기를 참조하므로 사연을 먼저 지운다.
        jdbc.update("delete from poll where id = ?", pollId);
        jdbc.update("delete from device where id = ?", voter);
        AiMemberFixture.delete(jdbc);
    }

    @Test
    void 기타_의견에_욕설이_있으면_400으로_거절하고_저장하지_않는다() {
        when(moderation.containsProfanity(any())).thenReturn(true);

        assertThatThrownBy(() -> service.submit(slug, null, voter, request()))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(VoteErrorCode.VOTE_OTHER_OPINION_REJECTED));
        assertThat(VoteErrorCode.VOTE_OTHER_OPINION_REJECTED.status().value()).isEqualTo(400);
        assertThat(count("select count(*) from vote where poll_id = ?")).isZero();
    }

    @Test
    void 검사를_통과한_기타_의견은_투표와_함께_저장한다() {
        when(moderation.containsProfanity(any())).thenReturn(false);

        // 투표 제출
        var result = service.submit(slug, null, voter, request());

        // 투표 저장 검증
        assertThat(count("select count(*) from vote where poll_id = ?")).isOne();

        // 기타 의견 본문 저장 검증
        assertThat(jdbc.queryForObject("""
            select o.body
            from other_opinion o
            join vote v on v.id = o.vote_id
            where v.poll_id = ?
            """, String.class, pollId)).isEqualTo(OPINION);

        assertThat(count("select juror_number from other_opinion where poll_id = ?"))
                .isOne();

        // 투표 제출 응답의 닉네임 검증
        assertThat(result.otherOpinions()).hasSize(1);

        assertThat(result.otherOpinions().getFirst().nickname()).isEqualTo("배심원1");

        // 판결 결과 조회 응답의 닉네임 검증
        assertThat(resultQuery
                        .getResult(slug, null, voter)
                        .otherOpinions()
                        .getFirst()
                        .nickname())
                .isEqualTo("배심원1");

        // 기타 의견 조회 응답의 닉네임 검증
        assertThat(opinionQuery
                        .getOpinions(slug, null, voter, null)
                        .data()
                        .otherOpinions()
                        .getFirst()
                        .nickname())
                .isEqualTo("배심원1");
    }

    @Test
    void 동시_제출된_같은_사연의_기타_의견은_연속된_번호를_갖는다() throws Exception {

        when(moderation.containsProfanity(any())).thenReturn(false);

        long secondVoter = insertDevice();

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        try (var executor = Executors.newFixedThreadPool(2)) {

            var first = executor.submit(() -> {
                ready.countDown();
                start.await();
                return service.submit(slug, null, voter, request());
            });

            var second = executor.submit(() -> {
                ready.countDown();
                start.await();
                return service.submit(slug, null, secondVoter, request());
            });

            try {
                assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            } finally {
                start.countDown();
            }

            first.get(20, TimeUnit.SECONDS);
            second.get(20, TimeUnit.SECONDS);

            assertThat(count("select count(*) from other_opinion where poll_id = ?"))
                    .isEqualTo(2);

            assertThat(jdbc.queryForList(
                            "select juror_number from other_opinion where poll_id = ? order by juror_number",
                            Long.class,
                            pollId))
                    .containsExactly(1L, 2L);

        } finally {
            jdbc.update("delete from poll where id = ?", pollId);

            jdbc.update("delete from device where id = ?", secondVoter);
        }
    }

    @Test
    void 삭제된_의견의_번호를_재사용하지_않는다() {
        service.submit(slug, null, voter, request());
        jdbc.update("delete from other_opinion where poll_id = ?", pollId);

        transactions.executeWithoutResult(status -> {
            status.setRollbackOnly();
            var result = service.submit(slug, null, insertDevice(), request());
            assertThat(count("select juror_number from other_opinion where poll_id = ?"))
                    .isEqualTo(2);
            assertThat(result.otherOpinions().getFirst().nickname()).isEqualTo("배심원2");
        });
    }

    @Test
    void 투표가_롤백되면_배심원_번호도_롤백된다() {
        transactions.executeWithoutResult(status -> {
            service.submit(slug, null, voter, request());
            status.setRollbackOnly();
        });
        assertThat(count("select last_juror_number from poll where id = ?")).isZero();
        assertThat(count("select count(*) from vote where poll_id = ?")).isZero();
    }

    @Test
    void 기존_회원과_비회원_표시명과_신규_번호가_세_응답에서_일치한다() {
        transactions.executeWithoutResult(status -> {
            status.setRollbackOnly();
            long memberDevice = insertDevice();
            jdbc.update("""
                    INSERT INTO member (kakao_subject, nickname, device_id, level_id)
                    SELECT ?, '기존 수달', ?, level_id FROM member WHERE id = ?
                    """, UUID.randomUUID().toString(), memberDevice, AiMemberFixture.ID);
            long memberId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
            insertOldOpinion(memberDevice, memberId);
            insertOldOpinion(insertDevice(), null);

            var preview = service.submit(slug, null, voter, request()).otherOpinions();
            assertThat(preview).extracting("nickname").containsExactly("배심원1", "비회원", "기존 수달");
            assertThat(resultQuery.getResult(slug, null, voter).otherOpinions()).isEqualTo(preview);
            var page = opinionQuery.getOpinions(slug, null, voter, null).data();
            assertThat(page.totalCount()).isEqualTo(3);
            assertThat(page.otherOpinions()).isEqualTo(preview);
            assertThat(opinionQuery
                            .getOpinions(slug, null, voter, preview.get(1).publicId())
                            .data()
                            .otherOpinions())
                    .containsExactly(preview.getLast());
        });
    }

    private void insertOldOpinion(long deviceId, Long memberId) {
        jdbc.update("""
                INSERT INTO vote (device_id, member_id, poll_id, decision_value, input_mode, read_full)
                VALUES (?, ?, ?, 10, 'BUTTON', FALSE)
                """, deviceId, memberId, pollId);
        jdbc.update("""
                INSERT INTO other_opinion (vote_id, poll_id, public_id, device_id, member_id, body, created_at)
                VALUES (LAST_INSERT_ID(), ?, ?, ?, ?, ?, '2025-01-01')
                """, pollId, com.swyp.vs.common.id.RandomIds.generate(), deviceId, memberId, OPINION);
    }

    private SubmitVoteRequest request() {
        return new SubmitVoteRequest(InputMode.BUTTON, "A", null, List.of(otherPublicId), OPINION, false, null);
    }

    private long count(String sql) {
        return jdbc.queryForObject(sql, Long.class, pollId);
    }

    private long insertDevice() {
        KeyHolder keys = new GeneratedKeyHolder();
        jdbc.update(
                connection -> {
                    PreparedStatement statement = connection.prepareStatement(
                            "insert into device (visitor_cookie_digest) values (unhex(sha2(?, 256)))",
                            Statement.RETURN_GENERATED_KEYS);
                    statement.setString(1, UUID.randomUUID().toString());
                    return statement;
                },
                keys);
        return keys.getKey().longValue();
    }
}
