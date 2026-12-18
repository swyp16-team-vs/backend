package com.swyp.vs.vote.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.swyp.vs.TestcontainersConfiguration;
import com.swyp.vs.auth.service.jwt.JwtAccessTokenIssuer;
import com.swyp.vs.common.id.RandomIds;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest(
        properties = {
            "spring.flyway.enabled=true",
            "spring.jpa.hibernate.ddl-auto=none",
            "auth.frontend-origin=https://app.example.com"
        })
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
public class VoteSubmissionConcurrencyIntegrationTest {
    /**투표 제출 동시성 테스트*/
    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate db;

    @Autowired
    JwtAccessTokenIssuer jwt;

    private final String slug = RandomIds.generate();
    private Cookie visitor;

    private Cookie secondVisitor;
    private final List<String> memberSubjects = new ArrayList<>();

    @BeforeEach
    void 공개_사연을_준비한다() {
        db.update("""
                INSERT INTO poll(slug, title, category, judge_type, option_a, option_b, body, visibility, expires_at)
                VALUES (?, '테스트', 'DAILY', 'BINARY', '가', '나', '본문', 'PUBLIC', UTC_TIMESTAMP() + INTERVAL 1 DAY)
                """, slug);
    }

    @AfterEach
    void 테스트_사연과_회원과_기기를_정리한다() {
        db.update("DELETE FROM poll WHERE slug = ?", slug);

        for (String subject : memberSubjects) {
            db.update("DELETE FROM member WHERE kakao_subject = ?", subject);
        }

        for (Cookie cookie : new Cookie[] {visitor, secondVisitor}) {
            if (cookie != null) {
                db.update("""
                    DELETE FROM device
                    WHERE visitor_cookie_digest = UNHEX(SHA2(?, 256))
                    """, cookie.getValue());
            }
        }
    }

    @Test // 여기서는 transactional 을 붙이지 않는다.
    void 같은_기기에서_동시에_투표하면_한_건만_저장된다() throws Exception {
        visitor = mvc.perform(get("/api/v1/polls/{slug}", slug))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getCookie("visitor_id");
        assertThat(visitor).isNotNull();

        var start = new CyclicBarrier(2);
        Callable<ResultActions> submitVote = () -> {
            var request = post("/api/v1/polls/{slug}/votes", slug)
                    .cookie(visitor)
                    .header("Origin", "https://app.example.com")
                    .contentType("application/json")
                    .content("""
                            {"inputMethod":"BUTTON","side":"A","fullRead":false}
                            """);

            start.await(5, TimeUnit.SECONDS);
            return mvc.perform(request);
        };

        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(submitVote);
            var second = pool.submit(submitVote);

            var responses = List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS));

            assertThat(responses)
                    .extracting(response -> response.andReturn().getResponse().getStatus())
                    .containsExactlyInAnyOrder(201, 409);

            for (var response : responses) {
                if (response.andReturn().getResponse().getStatus() == 409) {
                    response.andExpect(jsonPath("$.code").value("VOTE_ALREADY_EXISTS"));
                }
            }
        }

        Integer voteCount = db.queryForObject("""
                SELECT COUNT(*)
                FROM vote v
                JOIN poll p ON p.id = v.poll_id
                WHERE p.slug = ?
                """, Integer.class, slug);
        assertThat(voteCount).isOne();
    }

    @Test
    void 같은_회원이_서로_다른_두_기기에서_동시에_투표하면_한_건만_저장된다() throws Exception {
        // memberId 는 같고, visitor_id 는 다른 상태
        visitor = issueVisitorCookie();
        secondVisitor = issueVisitorCookie();

        long firstDeviceId = findDeviceId(visitor);
        long secondDeviceId = findDeviceId(secondVisitor);
        assertThat(firstDeviceId).isNotEqualTo(secondDeviceId);

        long memberId = createMember(firstDeviceId);

        var start = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(memberVote(start, memberId, firstDeviceId, visitor));
            var second = pool.submit(memberVote(start, memberId, secondDeviceId, secondVisitor));

            var responses = List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS));

            assertThat(responses)
                    .extracting(response -> response.andReturn().getResponse().getStatus())
                    .containsExactlyInAnyOrder(201, 409);

            for (var response : responses) {
                if (response.andReturn().getResponse().getStatus() == 409) {
                    response.andExpect(jsonPath("$.code").value("VOTE_ALREADY_EXISTS"));
                }
            }
        }

        // 사연의 전체 투표가 한 건이고, 그 한 건이 로그인한 회원의 투표인지 함께 확인한다.
        var savedMemberIds = db.queryForList("""
            SELECT v.member_id
            FROM vote v
            JOIN poll p ON p.id = v.poll_id
            WHERE p.slug = ?
            """, Long.class, slug);
        assertThat(savedMemberIds).containsExactly(memberId);
    }

    private Cookie issueVisitorCookie() throws Exception {
        Cookie cookie = mvc.perform(get("/api/v1/polls/{slug}", slug))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getCookie("visitor_id");

        assertThat(cookie).isNotNull();
        return cookie;
    }

    private long findDeviceId(Cookie cookie) {
        return db.queryForObject("""
            SELECT id FROM device
            WHERE visitor_cookie_digest = UNHEX(SHA2(?, 256))
            """, Long.class, cookie.getValue());
    }

    private Callable<ResultActions> memberVote(CyclicBarrier start, long memberId, long deviceId, Cookie cookie) {
        String accessToken = jwt.issue(memberId, deviceId, Instant.now());

        return () -> {
            var request = post("/api/v1/polls/{slug}/votes", slug)
                    .cookie(cookie)
                    .header("Authorization", "Bearer " + accessToken)
                    .header("Origin", "https://app.example.com")
                    .contentType("application/json")
                    .content("""
                        {"inputMethod":"BUTTON","side":"A","fullRead":false}
                        """);

            start.await(5, TimeUnit.SECONDS);
            return mvc.perform(request);
        };
    }

    @Test
    void 서로_다른_두_회원이_각자_다른_기기에서_동시에_투표하면_두_표가_저장된다() throws Exception {
        visitor = issueVisitorCookie();
        secondVisitor = issueVisitorCookie();

        long firstDevice = findDeviceId(visitor);
        long secondDevice = findDeviceId(secondVisitor);
        assertThat(firstDevice).isNotEqualTo(secondDevice);

        long firstMember = createMember(firstDevice);
        long secondMember = createMember(secondDevice);

        var start = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(memberVote(start, firstMember, firstDevice, visitor));
            var second = pool.submit(memberVote(start, secondMember, secondDevice, secondVisitor));

            first.get(10, TimeUnit.SECONDS).andExpect(status().isCreated());
            second.get(10, TimeUnit.SECONDS).andExpect(status().isCreated());
        }

        var savedMemberIds = db.queryForList("""
            SELECT v.member_id
            FROM vote v
            JOIN poll p ON p.id = v.poll_id
            WHERE p.slug = ?
            """, Long.class, slug);
        assertThat(savedMemberIds).containsExactlyInAnyOrder(firstMember, secondMember);
    }

    private long createMember(long deviceId) {
        String subject = RandomIds.generate();
        memberSubjects.add(subject);

        db.update("""
            INSERT INTO member(kakao_subject, nickname, device_id, level_id)
            SELECT ?, ?, ?, id FROM level WHERE level_number = 1
            """, subject, subject, deviceId);

        return db.queryForObject("SELECT id FROM member WHERE kakao_subject = ?", Long.class, subject);
    }
}
