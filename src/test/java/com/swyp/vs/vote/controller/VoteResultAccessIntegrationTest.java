package com.swyp.vs.vote.controller;

import static com.swyp.vs.vote.exception.VoteErrorCode.VOTE_RESULT_NOT_AVAILABLE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.swyp.vs.TestcontainersConfiguration;
import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.common.id.RandomIds;
import com.swyp.vs.poll.PollQuery;
import com.swyp.vs.vote.domain.Vote;
import com.swyp.vs.vote.repository.VoteRepository;
import com.swyp.vs.vote.service.VoteResultAccessService;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;


@SpringBootTest(
        properties = {
            "spring.flyway.enabled=true",
            "spring.jpa.hibernate.ddl-auto=none",
            "auth.frontend-origin=https://app.example.com"
        })
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class VoteResultAccessIntegrationTest {
    /** 비회원 판결 이어보기, 계정 투표 우선, 마감 전후 결과 접근,
     * 마감 전후 결과 접근, 같은 기기 서로 다른 회원일 경우 결과 조회 접근*/
    @Autowired
    JdbcTemplate db;

    @Autowired
    VoteResultAccessService accessService;

    @Autowired
    PollQuery pollQuery;

    @Autowired
    VoteRepository voteRepository;

    private final String slug = RandomIds.generate();

    @BeforeEach
    void 공개_사연을_준비한다() {
        db.update("""
                INSERT INTO poll(slug,title,category,judge_type,option_a,option_b,body,visibility,expires_at)
                VALUES (?, '테스트', 'DAILY', 'BINARY', '가', '나', '본문', 'PUBLIC', UTC_TIMESTAMP() + INTERVAL 1 DAY)
                """, slug);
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
