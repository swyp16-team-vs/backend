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
class PollPassIntegrationTest {
    /** 동시 패스와 투표 후 패스 거절*/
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
}
