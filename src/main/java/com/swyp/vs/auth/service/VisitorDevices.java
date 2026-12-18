package com.swyp.vs.auth.service;

import com.swyp.vs.auth.domain.Device;
import com.swyp.vs.auth.repository.DeviceRepository;
import java.time.Clock;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** visitor_id 쿠키 값으로 기기를 찾는다.
 * 처음 보는 값이면 기기를 만든다. DB에는 해시만 저장한다. */
@Service
@RequiredArgsConstructor
public class VisitorDevices {

    // 영문자, 숫자, 밑줄(_), 하이픈(-)만 사용해서 1~128자로 만든 문자열을 허용
    private static final Pattern VISITOR_ID = Pattern.compile("[A-Za-z0-9_-]{1,128}");

    private final DeviceRepository devices;
    private final Clock clock;

    // visitor_id 가 유효한지 확인
    public static boolean isValid(String visitorId) {
        return visitorId != null && VISITOR_ID.matcher(visitorId).matches();
    }

    //새로운 visitor_id 생성 및 db에 device 저장
    @Transactional
    public Long findOrCreate(String visitorId) {
        byte[] digest = OpaqueTokens.digest(visitorId);
        devices.ensureExists(digest, clock.instant());
        return devices.findByVisitorCookieDigest(digest)
            .map(Device::getId).orElseThrow();
    }

    //요청에 담긴 visitor_id가 이미 등록된 기기의 쿠키인지 확인
    //-> 등록이 되어있다면 조회만 한다. (device 데이터 생성X)
    @Transactional(readOnly = true)
    public Optional<Long> findExistingDeviceId(String visitorId){

        if(!isValid(visitorId)){
            return Optional.empty();
        }

        return devices.findByVisitorCookieDigest(OpaqueTokens.digest(visitorId))
            .map(Device::getId);
    }
}
