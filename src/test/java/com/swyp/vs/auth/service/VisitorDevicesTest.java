package com.swyp.vs.auth.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.swyp.vs.TestcontainersConfiguration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class VisitorDevicesTest {

    @Autowired
    private VisitorDevices devices;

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
