package com.swyp.vs.vote.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.swyp.vs.TestcontainersConfiguration;
import com.swyp.vs.common.id.RandomIds;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties = {"spring.flyway.enabled=true", "spring.jpa.hibernate.ddl-auto=none"})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
class TodayVoteIntegrationTest {
    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate db;

    @TestBean
    Clock clock;

    static Clock clock() {
        // 한국 시간 2031-01-01 00:01
        return Clock.fixed(Instant.parse("2030-12-31T15:01:00Z"), ZoneOffset.UTC);
    }

    @Test
    void 한국_자정부터_요청_시각까지_회원과_비회원_판결만_센다() throws Exception {
        String slug = RandomIds.generate();
        db.update("""
                INSERT INTO poll(slug,title,category,judge_type,option_a,option_b,body,visibility,expires_at)
                VALUES (?, '테스트', 'DAILY', 'BINARY', '가', '나', '본문', 'PUBLIC', '2031-02-01')
                """, slug);
        long poll = db.queryForObject("SELECT id FROM poll WHERE slug=?", Long.class, slug);
        addVote(poll, "2030-12-31 14:59:59.999999", false);
        addVote(poll, "2030-12-31 15:01:00.000001", false);

        mvc.perform(get("/api/v1/votes/today"))
                .andExpect(status().isOk())
                .andExpect(cookie().doesNotExist("visitor_id"))
                .andExpect(jsonPath("$.data.voteCount").value(0));

        addVote(poll, "2030-12-31 15:00:00.000000", true);
        addVote(poll, "2030-12-31 15:01:00.000000", false);

        mvc.perform(get("/api/v1/votes/today"))
                .andExpect(status().isOk())
                .andExpect(cookie().doesNotExist("visitor_id"))
                .andExpect(jsonPath("$.data.voteCount").value(2));
    }

    private void addVote(long poll, String utcTime, boolean loggedIn) {
        String key = RandomIds.generate();
        db.update("INSERT INTO device(visitor_cookie_digest) VALUES(UNHEX(SHA2(?,256)))", key);
        long device = db.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        Long member = null;
        if (loggedIn) {
            db.update("""
                    INSERT INTO member(kakao_subject,nickname,device_id,level_id)
                    SELECT ?,?,?,id FROM level WHERE level_number=1
                    """, key, key, device);
            member = db.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        }
        db.update("""
                INSERT INTO vote(member_id,device_id,poll_id,decision_value,input_mode,created_at)
                VALUES(?,?,?,10,'BUTTON',?)
                """, member, device, poll, utcTime);
    }
}
