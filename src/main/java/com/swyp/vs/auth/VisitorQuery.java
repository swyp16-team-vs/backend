package com.swyp.vs.auth;

import com.swyp.vs.auth.domain.Device;
import com.swyp.vs.auth.repository.DeviceRepository;
import com.swyp.vs.auth.service.OpaqueTokens;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 다른 도메인이 visitor_id 쿠키로 등록된 기기를 조회하는 통로. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class VisitorQuery {

    private final DeviceRepository deviceRepository;

    public Optional<Long> findDeviceId(String visitorId) {
        if (visitorId == null || visitorId.isBlank()) {
            return Optional.empty();
        }

        byte[] digest = OpaqueTokens.digest(visitorId);
        return deviceRepository.findByVisitorCookieDigest(digest).map(Device::getId);
    }
}
