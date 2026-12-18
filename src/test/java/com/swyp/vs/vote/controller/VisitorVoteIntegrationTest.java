package com.swyp.vs.vote.controller;

import static com.swyp.vs.vote.exception.VoteErrorCode.VOTE_RESULT_NOT_AVAILABLE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.swyp.vs.TestcontainersConfiguration;
import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.common.id.RandomIds;
import com.swyp.vs.poll.PollQuery;
import com.swyp.vs.vote.domain.Vote;
import com.swyp.vs.vote.repository.VoteRepository;
import com.swyp.vs.vote.service.VoteResultAccessService;
import jakarta.servlet.http.Cookie;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(
        properties = {
            "spring.flyway.enabled=true",
            "spring.jpa.hibernate.ddl-auto=none",
            "auth.frontend-origin=https://app.example.com"
        })
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class VisitorVoteIntegrationTest {
    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate db;

    @Autowired
    VoteResultAccessService accessService;

    @Autowired
    PollQuery pollQuery;

    @Autowired
    VoteRepository voteRepository;

    private final String slug = RandomIds.generate();
    private Cookie visitor;

    @BeforeEach
    void 공개_사연을_준비한다() {
        db.update("""
                INSERT INTO poll(slug,title,category,judge_type,option_a,option_b,body,visibility,expires_at)
                VALUES (?, '테스트', 'DAILY', 'BINARY', '가', '나', '본문', 'PUBLIC', UTC_TIMESTAMP() + INTERVAL 1 DAY)
                """, slug);
    }

    @AfterEach
    void 테스트_사연과_기기를_정리한다() {
        db.update("DELETE FROM poll WHERE slug=?", slug);
        if (visitor != null) {
            db.update("DELETE FROM device WHERE visitor_cookie_digest=UNHEX(SHA2(?,256))", visitor.getValue());
        }
    }

    private MockHttpServletRequestBuilder submit() {
        return post("/api/v1/polls/{slug}/votes", slug)
                .header("Origin", "https://app.example.com")
                .contentType("application/json")
                .content("""
                {"inputMethod":"BUTTON","side":"A","fullRead":false}
                """);
    }

    private void 같은_기기의_투표가_한_건인지_확인한다() {
        assertThat(db.queryForObject("""
                SELECT COUNT(*) FROM vote v JOIN device d ON d.id=v.device_id JOIN poll p ON p.id=v.poll_id
                WHERE p.slug=? AND d.visitor_cookie_digest=UNHEX(SHA2(?,256))
                """, Integer.class, slug, visitor.getValue()))
                .isOne();
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 129})
    void 유효한_쿠키가_없는_첫_투표는_기기만_저장하고_재시도에서_한_표를_저장한다(int cookieLength) throws Exception {
        var request = submit();
        String invalidValue = "a".repeat(cookieLength);
        if (cookieLength > 0) {
            request.cookie(new Cookie("visitor_id", invalidValue));
        }
        visitor = mvc.perform(request)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VOTE_VOTER_KEY_REQUIRED"))
                .andReturn()
                .getResponse()
                .getCookie("visitor_id");
        assertThat(visitor).isNotNull();
        assertThat(visitor.getValue()).isNotBlank().isNotEqualTo(invalidValue);
        // 요청 바깥의 별도 DB 조회로 첫 400 응답 이후에도 기기가 커밋됐는지 확인한다.
        assertThat(db.queryForObject(
                        "SELECT COUNT(*) FROM device WHERE visitor_cookie_digest=UNHEX(SHA2(?,256))",
                        Integer.class,
                        visitor.getValue()))
                .isOne();
        assertThat(db.queryForObject(
                        "SELECT COUNT(*) FROM vote JOIN poll ON poll.id=vote.poll_id WHERE poll.slug=?",
                        Integer.class,
                        slug))
                .isZero();
        mvc.perform(submit().cookie(visitor)).andExpect(status().isCreated());
        같은_기기의_투표가_한_건인지_확인한다();
    }

    @Test
    void 상세에서_발급받은_기기는_첫_투표에_성공한다() throws Exception {
        visitor = mvc.perform(get("/api/v1/polls/{slug}", slug))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getCookie("visitor_id");
        assertThat(visitor).isNotNull();
        var submitted = mvc.perform(submit().cookie(visitor))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.poll.slug").value(slug))
                .andExpect(jsonPath("$.data.result").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.data.otherOpinionCount").value(0))
                .andExpect(jsonPath("$.data.otherOpinions").isArray())
                .andReturn()
                .getResponse()
                .getContentAsString(java.nio.charset.StandardCharsets.UTF_8);

        // 추가 투표가 없는 동일 기기의 재조회 결과는 제출 직후 응답과 일치한다.
        mvc.perform(get("/api/v1/polls/{slug}/result", slug).cookie(visitor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.poll.slug").value(slug))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                        .json(submitted, org.springframework.test.json.JsonCompareMode.STRICT));
        같은_기기의_투표가_한_건인지_확인한다();
    }

    @Test
    void 동시_패스는_한_행이며_이후_투표하면_패스할_수_없다() throws Exception {
        visitor = mvc.perform(get("/api/v1/polls/{slug}", slug))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getCookie("visitor_id");
        var start = new java.util.concurrent.CyclicBarrier(2);
        java.util.concurrent.Callable<Integer> pass = () -> {
            start.await(5, java.util.concurrent.TimeUnit.SECONDS);
            return mvc.perform(post("/api/v1/polls/{slug}/passes", slug)
                            .cookie(visitor)
                            .header("Origin", "https://app.example.com"))
                    .andReturn()
                    .getResponse()
                    .getStatus();
        };
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var first = pool.submit(pass);
            var second = pool.submit(pass);
            assertThat(first.get()).isEqualTo(204);
            assertThat(second.get()).isEqualTo(204);
        }
        assertThat(db.queryForObject(
                        "SELECT COUNT(*) FROM poll_pass pp JOIN poll p ON p.id=pp.poll_id WHERE p.slug=?",
                        Integer.class,
                        slug))
                .isOne();
        mvc.perform(get("/api/v1/polls/{slug}/result", slug).cookie(visitor)).andExpect(status().isForbidden());
        mvc.perform(submit().cookie(visitor)).andExpect(status().isCreated());
        mvc.perform(post("/api/v1/polls/{slug}/passes", slug)
                        .cookie(visitor)
                        .header("Origin", "https://app.example.com"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("VOTE_ALREADY_EXISTS"));
    }

    @Test
    @Transactional
    void 비회원으로_남긴_판결은_같은_기기에서_로그인한_후에도_볼_수_있다() {
        long device = createDevice();
        long member = createMember(device);
        long guestVote = saveVote(null, device, 10);

        var beforeLogin = accessService.getAccess(slug, null, device);
        var afterLogin = accessService.getAccess(slug, member, device);

        assertThat(beforeLogin.myVote().map(Vote::getId)).contains(guestVote);
        assertThat(afterLogin.myVote().map(Vote::getId)).contains(guestVote);
    }

    @Test
    @Transactional
    void 계정_투표와_현재_기기의_비회원_투표가_모두_있으면_계정_투표를_보여준다() {
        long pc = createDevice();
        long phone = createDevice();
        long member = createMember(pc);

        long accountVote = saveVote(member, pc, 10);
        long guestVote = saveVote(null, phone, 0);

        var beforeLogin = accessService.getAccess(slug, null, phone);
        var afterLogin = accessService.getAccess(slug, member, phone);

        assertThat(beforeLogin.myVote().map(Vote::getId)).contains(guestVote);
        assertThat(afterLogin.myVote().map(Vote::getId)).contains(accountVote);
    }

    @Test
    @Transactional
    void 같은_기기의_다른_회원_투표로는_진행_중인_결과를_열_수_없다() {
        long sharedDevice = createDevice();
        long memberA = createMember(sharedDevice);
        long memberB = createMember(createDevice());
        saveVote(memberA, sharedDevice, 10);

        // A가 로그아웃한 상태
        assertResultUnavailable(null, sharedDevice);

        // 같은 브라우저에서 아직 투표하지 않은 B가 로그인한 상태
        assertResultUnavailable(memberB, sharedDevice);
    }

    @Test
    @Transactional
    void 마감_후에는_결과를_볼_수_있지만_다른_회원의_판결은_내_투표로_보이지_않는다() {
        long sharedDevice = createDevice();
        long memberA = createMember(sharedDevice);
        long memberB = createMember(createDevice());
        saveVote(memberA, sharedDevice, 10);

        Instant expiresAt = pollQuery.getPublicPollForVoteResult(slug).summary().expiresAt();
        Clock closedClock = Clock.fixed(expiresAt, ZoneOffset.UTC);
        var closedAccessService = new VoteResultAccessService(pollQuery, voteRepository, closedClock);

        // 마감됐으므로 둘 다 결과를 열 수 있고, A의 투표는 어느 쪽에도 반환되지 않는다.
        assertThat(closedAccessService.getAccess(slug, null, sharedDevice).myVote())
                .isEmpty();
        assertThat(closedAccessService.getAccess(slug, memberB, sharedDevice).myVote())
                .isEmpty();
    }

    private void assertResultUnavailable(Long memberId, long deviceId) {
        assertThatThrownBy(() -> accessService.getAccess(slug, memberId, deviceId))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(VOTE_RESULT_NOT_AVAILABLE));
    }

    private long createDevice() {
        db.update("INSERT INTO device(visitor_cookie_digest) VALUES (UNHEX(SHA2(?, 256)))", RandomIds.generate());
        return db.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    private long createMember(long deviceId) {
        String key = RandomIds.generate();
        db.update("""
            INSERT INTO member(kakao_subject, nickname, device_id, level_id)
            SELECT ?, ?, ?, id FROM level WHERE level_number = 1
            """, key, key, deviceId);
        return db.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    private long saveVote(Long memberId, long deviceId, int decisionValue) {
        db.update("""
            INSERT INTO vote(member_id, device_id, poll_id, decision_value, input_mode)
            SELECT ?, ?, id, ?, 'BUTTON' FROM poll WHERE slug = ?
            """, memberId, deviceId, decisionValue, slug);
        return db.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }
}
