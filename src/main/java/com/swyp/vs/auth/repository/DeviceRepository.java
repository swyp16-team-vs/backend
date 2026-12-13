package com.swyp.vs.auth.repository;

import com.swyp.vs.auth.domain.Device;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DeviceRepository extends JpaRepository<Device, Long> {
    // visitor_id 해시 값으로 device 찾기
    Optional<Device> findByVisitorCookieDigest(byte[] visitorCookieDigest);

    // 같은 visitor_id에 대해 device 행을 한번만 만든다.
    @Modifying
    @Query(value = """
        INSERT INTO device (visitor_cookie_digest, created_at)
        VALUES (:digest, :now)
        ON DUPLICATE KEY UPDATE id = id
""", nativeQuery = true)
    void ensureExists(@Param("digest") byte[] digest, @Param("now") Instant now);
}
