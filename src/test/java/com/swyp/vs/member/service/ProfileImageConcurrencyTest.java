package com.swyp.vs.member.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.swyp.vs.DatabaseCleaner;
import com.swyp.vs.TestMemberRegistration;
import com.swyp.vs.TestcontainersConfiguration;
import com.swyp.vs.member.MemberQuery;
import com.swyp.vs.member.dto.request.ChangeProfileImageRequest;
import com.swyp.vs.member.repository.MemberRepository;
import java.time.Instant;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class ProfileImageConcurrencyTest {

    @Autowired
    JdbcTemplate db;

    @Autowired
    MemberQuery memberQuery;

    @Autowired
    MemberRepository members;

    @Autowired
    MemberService service;

    @Autowired
    TransactionTemplate tx;

    @BeforeEach
    void setUp() {
        DatabaseCleaner.clean(db);
    }

    @AfterEach
    void tearDown() {
        DatabaseCleaner.clean(db);
    }

    @Test
    void 이미지_변경_중에_커밋된_레벨업과_닉네임_변경을_덮어쓰지_않는다() throws Exception {
        db.update("INSERT INTO device(id, visitor_cookie_digest) VALUES (1, UNHEX(SHA2('image', 256)))");
        long memberId = TestMemberRegistration.register(memberQuery, tx, "image", 1L, Instant.now(), true)
                .id();
        long levelTwo = db.queryForObject("SELECT id FROM `level` WHERE level_number = 2", Long.class);

        try (var pool = Executors.newSingleThreadExecutor()) {
            Future<?> imageChange = tx.execute(status -> {
                members.promoteLevel(memberId, levelTwo, Instant.now());
                db.update("UPDATE `member` SET nickname = '새로운 닉네임' WHERE id = ?", memberId);

                var change = pool.submit(() -> service.changeProfileImage(memberId, new ChangeProfileImageRequest(7)));
                // 레벨업이 커밋되기 전이라 이미지 변경은 회원 행 잠금에서 기다린다.
                assertThatThrownBy(() -> change.get(1, TimeUnit.SECONDS)).isInstanceOf(TimeoutException.class);
                return change;
            });
            imageChange.get(10, TimeUnit.SECONDS);
        }

        var saved = members.findById(memberId).orElseThrow();
        assertThat(saved.getImgProfile()).isEqualTo(7);
        assertThat(saved.getLevelId()).isEqualTo(levelTwo);
        assertThat(saved.getNickname()).isEqualTo("새로운 닉네임");
    }
}
