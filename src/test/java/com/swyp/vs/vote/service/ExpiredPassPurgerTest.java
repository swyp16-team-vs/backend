package com.swyp.vs.vote.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.swyp.vs.TestcontainersConfiguration;
import com.swyp.vs.common.id.RandomIds;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
class ExpiredPassPurgerTest {

    @Autowired
    JdbcTemplate db;

    @Autowired
    ExpiredPassPurger purger;

    @Test
    void 마감한_사연의_패스만_지운다() {
        long device = insertDevice();
        long closed = insertPoll(-1);
        long open = insertPoll(1);
        pass(device, closed);
        pass(insertDevice(), closed);
        pass(device, open);

        purger.purge();

        assertThat(passes(closed)).isZero();
        assertThat(passes(open)).isOne();
    }

    private long insertPoll(int expiresInDays) {
        db.update("""
                INSERT INTO poll(slug,title,category,judge_type,option_a,option_b,body,visibility,created_at,expires_at)
                VALUES (?, '테스트', 'DAILY', 'BINARY', '가', '나', '본문', 'PUBLIC',
                        UTC_TIMESTAMP() - INTERVAL 2 DAY, UTC_TIMESTAMP() + INTERVAL ? DAY)
                """, RandomIds.generate(), expiresInDays);
        return lastId();
    }

    private long insertDevice() {
        db.update("INSERT INTO device(visitor_cookie_digest) VALUES (UNHEX(SHA2(?, 256)))", RandomIds.generate());
        return lastId();
    }

    private void pass(long device, long poll) {
        db.update("INSERT INTO poll_pass(device_id, poll_id) VALUES (?, ?)", device, poll);
    }

    private int passes(long poll) {
        return db.queryForObject("SELECT COUNT(*) FROM poll_pass WHERE poll_id = ?", Integer.class, poll);
    }

    private long lastId() {
        return db.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }
}
