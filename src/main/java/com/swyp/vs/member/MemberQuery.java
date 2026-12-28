package com.swyp.vs.member;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;

public interface MemberQuery {
    // 카카오 회원번호로 기존 회원을 조회한다.
    Optional<Account> findByKakaoSubject(String subject);

    /**
     * 회원 가입 시, 닉네임 결정.
     */
    // 후보를 조회, lock은 걸지 않는다.
    Optional<String> findSignupNicknameCandidate();

    // guard 를 잠그고, 점유 여부를 확인
    // true면 트랜잭션 종료까지 해당 이름의 guard를 보유한다.
    boolean lockAndCheckSignupNickname(String nickname);

    Account registerKakaoMember(
            String subject,
            long deviceId,
            Map<AgreementType, String> versions,
            Instant now,
            boolean firstBonusEligible,
            int imgProfile,
            String nickname);

    enum AgreementType {
        MINIMUM_AGE,
        TERMS,
        PRIVACY
    }

    record Account(long id, String nickname) {}

    // 세션을 변경하기 전에 회원 행에 쓰기 잠금을 건다. 이미 삭제된 회원이면 잠금을 획득하지 못했음을 반환
    boolean lockForSessionChange(long memberId);

    // 지정한 ID의 회원이 현재 저장소에 존재하는지 확인한다
    boolean existsById(long memberId);

    // 인증된 memberId 에 대응하는 카카오 회원번호(kakaoSubject) 조회
    Optional<String> findWithdrawalSubject(long memberId);

    // 웹훅 수신 시점에 존재하던 회원을 조회
    Optional<Account> findAtUnlink(String subject, Instant received);

    // 탈퇴 접수 시 공개 및 검수 중인 사연을 숨긴다.
    void hideAuthoredPolls(long memberId);

    // 멤버가 작성한 사연들을 삭제한다. 회원을 삭제한다.
    // 연결된 데이터는 외래 키 정책에 따라 삭제하거나 회원 연결을 해제한다.
    void deleteWithdrawnMember(long memberId, Instant now);

    // 30일 보관기한이 지난 삭제 사연을 오래된 순으로 파기한다.
    void purgeDeletedPolls(Instant cutoff);

    // 회원가입 시 첫 보상 지급 자격을 확인한다.
    boolean isFirstBonusEligible(long memberId);

    // 현재 레벨 번호. 적립 전후를 비교해 레벨업을 판단한다. 회원이 없으면 예외
    int getLevelNumber(long memberId);
}
