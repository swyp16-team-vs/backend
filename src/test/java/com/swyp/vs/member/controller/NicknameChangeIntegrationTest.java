package com.swyp.vs.member.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.swyp.vs.TestcontainersConfiguration;
import com.swyp.vs.auth.service.jwt.JwtAccessTokenIssuer;
import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.member.dto.request.ChangeNicknameRequest;
import com.swyp.vs.member.repository.MemberRepository;
import com.swyp.vs.member.service.NicknameService;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(
        properties = {
            "spring.flyway.enabled=true",
            "spring.jpa.hibernate.ddl-auto=none",
            "auth.frontend-origin=https://app.example.com"
        })
@AutoConfigureMockMvc
class NicknameChangeIntegrationTest {
    @Autowired
    JdbcTemplate db;

    @Autowired
    MemberRepository members;

    @Autowired
    NicknameService service;

    @Autowired
    PlatformTransactionManager manager;

    @Autowired
    MockMvc mvc;

    @Autowired
    JwtAccessTokenIssuer jwt;

    private static final String TARGET = "공정한 수달";

    @BeforeEach
    void setUp() {
        create(701, "침착한 토끼");
        create(702, "다정한 펭귄");
    }

    private void create(long id, String nickname) {
        db.update("insert into device(id,visitor_cookie_digest) values (?,unhex(sha2(?,256)))", id, "test" + id);
        db.update("""
                insert into `member`(
                id, kakao_subject, nickname, device_id, level_id, img_profile )
                select ?,?,?,?,id,1
                from `level`
                where level_number = 1
                """, id, "test" + id, nickname, id);
    }

    @AfterEach
    void clean() {
        db.update("delete from `member` where id in (701,702)");
        db.update("delete from device where id in (701,702)");
    }

    private String saved(long id) {
        return members.findById(id).orElseThrow().getNickname();
    }

    private MockHttpServletRequestBuilder change(String nickname) {
        return patch("/api/v1/members/me/nickname")
                .header("Authorization", "Bearer " + jwt.issue(701, 701, Instant.now()))
                .header("Origin", "https://app.example.com")
                .contentType("application/json")
                .content("{\"nickname\":\"" + nickname + "\"}");
    }

    @Test
    void 변경과_동일_요청_재시도는_성공한다() throws Exception {
        for (int i = 0; i < 2; i++) {
            mvc.perform(change(TARGET))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.nickname").value(TARGET));
        }
        assertThat(saved(701)).isEqualTo(TARGET);
    }

    @Test
    void 중복은_409이고_기존값을_유지한다() throws Exception {
        mvc.perform(change("다정한 펭귄"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MEMBER_NICKNAME_ALREADY_IN_USE"));
        assertThat(saved(701)).isEqualTo("침착한 토끼");
    }

    @Test
    void 잘못된_조합과_공백은_거절한다() throws Exception {
        for (String name : new String[] {"없는 수달", "공정한  수달", "공정한 수달 "})
            mvc.perform(change(name))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("MEMBER_NICKNAME_CONFIRMATION_INVALID"));
        for (String name : new String[] {" ", "가".repeat(82)})
            mvc.perform(change(name))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"));
        assertThat(saved(701)).isEqualTo("침착한 토끼");
    }

    @Test
    void 인증과_출처를_검증한다() throws Exception {
        mvc.perform(change(TARGET).with(r -> {
                    r.removeHeader("Origin");
                    return r;
                }))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTH_INVALID_ORIGIN"));
        mvc.perform(change(TARGET).with(r -> {
                    r.removeHeader("Authorization");
                    return r;
                }))
                .andExpect(status().isUnauthorized());
        assertThat(saved(701)).isEqualTo("침착한 토끼");
    }

    // 두 트랜잭션이 모두 닉네임이 비어 있는 시점의 스냅샷을 읽도록 한다.
    private String attempt(long id, String target, CyclicBarrier gate) {
        var tx = new TransactionTemplate(manager);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        try {
            return tx.execute(status -> {
                assertThat(members.existsByNickname(target)).isFalse();
                try {
                    gate.await(10, TimeUnit.SECONDS);
                } catch (Exception e) {
                    throw new AssertionError(e);
                }
                return service.changeNickname(id, new ChangeNicknameRequest(target))
                        .nickname();
            });
        } catch (BusinessException e) {
            return e.getErrorCode().name();
        }
    }

    private List<String> race(long second, String other) throws Exception {
        var gate = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(() -> attempt(701, TARGET, gate));
            var b = pool.submit(() -> attempt(second, other, gate));
            return List.of(a.get(20, TimeUnit.SECONDS), b.get(20, TimeUnit.SECONDS));
        }
    }

    @RepeatedTest(5)
    void 두_회원이_같은_닉네임을_저장하면_한_명만_성공한다() throws Exception {
        var results = race(702, TARGET);
        assertThat(results).containsExactlyInAnyOrder(TARGET, "MEMBER_NICKNAME_ALREADY_IN_USE");
        assertThat(saved(701)).isEqualTo(results.get(0).equals(TARGET) ? TARGET : "침착한 토끼");
        assertThat(saved(702)).isEqualTo(results.get(1).equals(TARGET) ? TARGET : "다정한 펭귄");
    }

    @RepeatedTest(5)
    void 동일_회원의_동시_변경은_모두_성공한다() throws Exception {
        String other = "용감한 고양이";
        assertThat(race(701, other)).containsExactly(TARGET, other);
        assertThat(saved(701)).isIn(TARGET, other);
    }

    @Test
    void 같은_회원의_동일_닉네임_동시_저장은_멱등하다() throws Exception {
        assertThat(race(701, TARGET)).containsExactly(TARGET, TARGET);
        assertThat(saved(701)).isEqualTo(TARGET);
    }

    @Test
    void 이전_값을_읽은_요청도_마지막에_저장하면_그_값이_남는다() {
        var tx = new TransactionTemplate(manager);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        var first = new TransactionTemplate(manager);
        first.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        String other = "용감한 고양이";
        tx.executeWithoutResult(outer -> {
            assertThat(saved(701)).isEqualTo("침착한 토끼");
            first.executeWithoutResult(inner -> {
                assertThat(service.changeNickname(701, new ChangeNicknameRequest(TARGET))
                                .nickname())
                        .isEqualTo(TARGET);
            });
            assertThat(service.changeNickname(701, new ChangeNicknameRequest(other))
                            .nickname())
                    .isEqualTo(other);
        });
        assertThat(saved(701)).isEqualTo(other);
    }
}
