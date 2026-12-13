package com.swyp.vs.member;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;

public interface MemberQuery {
    Optional<Account> findByKakaoSubject(String subject);

    Account registerKakaoMember(String subject, long deviceId, Map<AgreementType, String> versions, Instant now);

    boolean lockForSessionChange(long memberId);

    enum AgreementType {
        MINIMUM_AGE,
        TERMS,
        PRIVACY
    }

    // 지정한 ID의 회원이 현재 저장소에 존재하는지 확인한다
    boolean existsById(long memberId);

    record Account(long id, String nickname) {}
}
