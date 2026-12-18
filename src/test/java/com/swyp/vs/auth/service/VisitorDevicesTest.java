package com.swyp.vs.auth.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.swyp.vs.TestcontainersConfiguration;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class VisitorDevicesTest {

    @Autowired
    private VisitorDevices devices;

    @Autowired
    private JdbcTemplate db;

    @Test
    void 같은_쿠키의_동시_최초_요청은_기기_한_개를_공유한다() throws Exception {
        // 같은 쿠키로 두 요청이 동시에 들어오면 같은 device id 를 받고
        // db에 device 가 하나만 저장된다.
        String visitorId = UUID.randomUUID().toString();
        var start = new CyclicBarrier(2);
        Callable<Long> request = () -> {
            start.await(10, TimeUnit.SECONDS);
            return devices.findOrCreate(visitorId);
        };
        try (var workers = Executors.newFixedThreadPool(2)) {
            var first = workers.submit(request);
            var second = workers.submit(request);
            assertThat(first.get(15, TimeUnit.SECONDS)).isEqualTo(second.get(15, TimeUnit.SECONDS));
            assertThat(db.queryForObject(
                            "SELECT COUNT(*) FROM device WHERE visitor_cookie_digest=UNHEX(SHA2(?,256))",
                            Integer.class,
                            visitorId))
                    .isOne();
        } finally {
            db.update("DELETE FROM device WHERE visitor_cookie_digest=UNHEX(SHA2(?,256))", visitorId);
        }
    }

    @Test
    void 같은_쿠키는_같은_기기로_찾는다() {
        String visitorId = UUID.randomUUID().toString();

        Long first = devices.findOrCreate(visitorId);

        assertThat(devices.findOrCreate(visitorId)).isEqualTo(first);
        assertThat(devices.findOrCreate(UUID.randomUUID().toString())).isNotEqualTo(first);
    }

    @Test
    void 발급_형식의_값만_쿠키로_인정한다() {
        assertThat(VisitorDevices.isValid("aZ09_-")).isTrue();
        assertThat(VisitorDevices.isValid(null)).isFalse();
        assertThat(VisitorDevices.isValid("")).isFalse();
        assertThat(VisitorDevices.isValid("a b")).isFalse();
        assertThat(VisitorDevices.isValid("a".repeat(129))).isFalse();
    }
}
