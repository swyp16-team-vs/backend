package com.swyp.vs;

import com.swyp.vs.member.MemberQuery;
import java.time.Instant;
import java.util.Map;
import org.springframework.transaction.support.TransactionTemplate;

public final class TestMemberRegistration {

    private static final int MAX_ATTEMPTS = 2;
    private static final int PROFILE_IMAGE = 1;

    private static final Map<MemberQuery.AgreementType, String> AGREEMENTS = Map.of(
            MemberQuery.AgreementType.MINIMUM_AGE, "1",
            MemberQuery.AgreementType.TERMS, "1",
            MemberQuery.AgreementType.PRIVACY, "1");

    private TestMemberRegistration() {}

    public static MemberQuery.Account register(
            MemberQuery members,
            TransactionTemplate tx,
            String subject,
            long deviceId,
            Instant now,
            boolean firstBonusEligible) {

        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            String nickname = members.findSignupNicknameCandidate()
                    .orElseThrow(() -> new IllegalStateException("테스트 회원에게 배정할 닉네임이 없습니다."));

            MemberQuery.Account account = tx.execute(status -> {
                if (!members.lockAndCheckSignupNickname(nickname)) {
                    return null;
                }

                return members.registerKakaoMember(
                        subject, deviceId, AGREEMENTS, now, firstBonusEligible, PROFILE_IMAGE, nickname);
            });

            if (account != null) {
                return account;
            }
        }

        throw new IllegalStateException("테스트 회원의 닉네임 후보가 연속으로 선점됐습니다.");
    }
}
