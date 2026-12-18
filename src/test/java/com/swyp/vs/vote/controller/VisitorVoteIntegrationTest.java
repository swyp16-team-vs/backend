package com.swyp.vs.vote.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.swyp.vs.TestcontainersConfiguration;
import com.swyp.vs.common.id.RandomIds;
import jakarta.servlet.http.Cookie;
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

@SpringBootTest(
        properties = {
            "spring.flyway.enabled=true",
            "spring.jpa.hibernate.ddl-auto=none",
            "auth.frontend-origin=https://app.example.com"
        })
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class VisitorVoteIntegrationTest {
    /** visitor_id 쿠키 발급, 재시도, 투표 제출 후 결과 재조회 등*/
    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate db;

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
    void 미등록_쿠키로_투표하면_거절되고_새로_발급된_쿠키로_재시도하면_성공한다() throws Exception {
        // 형식은 맞지만 db에 등록되지 않은 visitor_id 쿠키를 가져온 경우
        // 400 으로 거절되고 새롭게 쿠키가 발급된다.
        // 새롭게 발급된 쿠키로 재시도하면 성공한다.
        String unknownVisitorId = java.util.UUID.randomUUID().toString();
        String countDeviceSql = """
            SELECT COUNT(*) FROM device
            WHERE visitor_cookie_digest = UNHEX(SHA2(?, 256))
            """;
        assertThat(db.queryForObject(countDeviceSql, Integer.class, unknownVisitorId))
                .isZero();

        // 첫 요청은 400이고, 응답에는 서버가 새로 발급한 쿠키가 담긴다.
        visitor = mvc.perform(submit().cookie(new Cookie("visitor_id", unknownVisitorId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VOTE_VOTER_KEY_REQUIRED"))
                .andReturn()
                .getResponse()
                .getCookie("visitor_id");

        assertThat(visitor).isNotNull();
        assertThat(visitor.getValue()).isNotBlank().isNotEqualTo(unknownVisitorId);

        // 요청으로 받은 값은 등록하지 않고, 서버가 발급한 값만 등록한다.
        assertThat(db.queryForObject(countDeviceSql, Integer.class, unknownVisitorId))
                .isZero();
        assertThat(db.queryForObject(countDeviceSql, Integer.class, visitor.getValue()))
                .isOne();

        assertThat(db.queryForObject("""
            SELECT COUNT(*) FROM vote v
            JOIN poll p ON p.id = v.poll_id
            WHERE p.slug = ?
            """, Integer.class, slug)).isZero();

        // 같은 사연에 새 쿠키를 돌려보내면 한 표가 저장된다.
        mvc.perform(submit().cookie(visitor)).andExpect(status().isCreated());
        같은_기기의_투표가_한_건인지_확인한다();
    }
}
