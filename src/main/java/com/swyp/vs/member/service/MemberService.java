package com.swyp.vs.member.service;

import com.swyp.vs.member.MemberQuery;
import com.swyp.vs.member.domain.Consent;
import com.swyp.vs.member.domain.Level;
import com.swyp.vs.member.domain.Member;
import com.swyp.vs.member.dto.request.ChangeProfileImageRequest;
import com.swyp.vs.member.dto.response.ChangeProfileImageResponse;
import com.swyp.vs.member.dto.response.MemberProfileResponse;
import com.swyp.vs.member.dto.response.MyPollCountResponse;
import com.swyp.vs.member.repository.ConsentRepository;
import com.swyp.vs.member.repository.LevelRepository;
import com.swyp.vs.member.repository.MemberRepository;
import com.swyp.vs.member.repository.NicknameWordRepository;
import com.swyp.vs.reward.RewardQuery;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MemberService implements MemberQuery {

    private static final int DEFAULT_LEVEL_NUMBER = 1;
    private final MemberRepository members;
    private final ConsentRepository consents;
    private final LevelRepository levels;
    private final NicknameGenerator nicknameGenerator;
    private final RewardQuery rewards;
    private final NicknameWordRepository nicknameWords;

    /**
     * 카카오 회원번호로 기존 회원 조회한다.
     * 연결된 계정이 없다면 빈 결과 반환한다.
     */
    @Override
    public Optional<Account> findByKakaoSubject(String subject) {
        return members.findByKakaoSubject(subject).map(member -> new Account(member.getId(), member.getNickname()));
    }

    /**
     * 사용 가능한 닉네임들을 조회한다.
     */
    @Override
    public Optional<String> findSignupNicknameCandidate() {
        return nicknameGenerator.findAvailable();
    }
    /**
     * 가입 트랜잭션 안에서 사용하는, 닉네임 guard 에 lock 을 건다. -> 닉네임이 비어있는지 확인
     */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean lockAndCheckSignupNickname(String nickname) {
        nicknameWords
                .lockNicknameGuard(nickname)
                .orElseThrow(() -> new IllegalStateException("가입 닉네임의 guard 행이 없습니다."));

        // 닉네임이 비어있는지 확인
        return !members.existsByNickname(nickname);
    }

    /**
     * 가입에 필요한 기본 레벨과 이미지, 닉네임으로 회원을 등록한다.
     * 약관 동의 이력을 저장하고 인증 처리에 필요한 회원 정보를 반환한다.
     */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Account registerKakaoMember(
            String subject,
            long deviceId,
            Map<AgreementType, String> versions,
            Instant now,
            boolean firstBonusEligible,
            int imgProfile,
            String nickname) {

        var level = levels.findByLevelNumber(DEFAULT_LEVEL_NUMBER)
                .orElseThrow(() -> new IllegalStateException("가입 기본 레벨이 없습니다."));

        Member member = new Member(subject, nickname, deviceId, level.getId(), imgProfile);

        // 30 이내에 재가입한 회원의 첫 행동 보너스를 제한
        if (!firstBonusEligible) {
            member.restrictFirstBonus();
        }

        members.save(member);

        Long memberId = member.getId();
        consents.saveAll(List.of(
                new Consent(memberId, Consent.Kind.MINIMUM_AGE, versions.get(AgreementType.MINIMUM_AGE), now),
                new Consent(memberId, Consent.Kind.TERMS, versions.get(AgreementType.TERMS), now),
                new Consent(memberId, Consent.Kind.PRIVACY, versions.get(AgreementType.PRIVACY), now)));

        return new Account(memberId, member.getNickname());
    }

    /**
     * 세션을 변경하기 전에 회원 행에 쓰기 잠금을 건다.
     * 이미 삭제된 회원이면 잠금을 획득하지 못했음을 반환한다.
     */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean lockForSessionChange(long memberId) {
        return members.findByIdForSessionUpdate(memberId).isPresent();
    }

    /**
     * 회원 ID에 해당하는 계정이 남아 있는지 확인한다.
     * 삭제된 계정의 액세스 토큰 사용을 차단하는 데 사용한다.
     */
    @Override
    public boolean existsById(long memberId) {
        return members.existsById(memberId);
    }

    /**
     * 인증된 memberId 에 대응하는 카카오 회원번호를 조회한다.
     */
    @Override
    public Optional<String> findWithdrawalSubject(long memberId) {

        return members.findById(memberId).map(Member::getKakaoSubject);
    }

    /**
     * 웹훅 수신 시점에 존재하던 회원만 찾는다. 기존 계정 삭제 후 재가입한 새 계정의 탈퇴를 예방한다.
     */
    @Override
    public Optional<Account> findAtUnlink(String subject, Instant received) {

        return members.findByKakaoSubject(subject)
                .filter(member -> !member.getCreatedAt().isAfter(received))
                .map(member -> new Account(member.getId(), member.getNickname()));
    }

    /**
     * 탈퇴 접수 시 공개 및 검수 중인 사연을 숨긴다.
     */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void hideAuthoredPolls(long memberId) {
        members.hideAuthoredPolls(memberId);
    }

    /**
     * 작성 사연의 삭제를 확정하고 포인트와 회원을 삭제한다.
     * 연결된 데이터는 외래 키 정책에 따른다.
     */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void deleteWithdrawnMember(long memberId, Instant now) {

        members.deleteAuthoredPolls(memberId, now); // 작성자가 쓴 사연

        members.deleteById(memberId);
        members.flush();
    }
    /**
     * 보관 기한이 지난 삭제 사연을 오래된 순으로 파기한다.
     * 사연에 달린 투표와 의견은 외래 키의 연쇄 삭제에 맡긴다.
     */
    @Override
    @Transactional
    public void purgeDeletedPolls(Instant cutoff) {

        members.purgeDeletedPolls(cutoff);
    }

    /**
     * 보상 처리기가 첫 사연·판결·출석 시점에 가입 당시의 지급 자격을 확인한다.
     * 삭제된 계정은 지급 대상에서 제외한다.
     */
    @Override
    public boolean isFirstBonusEligible(long memberId) {

        return members.findById(memberId).map(Member::isFirstBonusEligible).orElse(false);
    }

    @Override
    public int getLevelNumber(long memberId) {
        return members.findLevelNumber(memberId).orElseThrow(() -> new IllegalStateException("회원을 찾을 수 없습니다."));
    }

    /**
     * 내 정보 조회
     */
    public MemberProfileResponse getMyProfile(long memberId) {
        Member member = members.findById(memberId).orElseThrow(() -> new IllegalStateException("회원을 찾을 수 없습니다."));

        Level currentLevel =
                levels.findById(member.getLevelId()).orElseThrow(() -> new IllegalStateException("회원 레벨을 찾을 수 없습니다."));

        int totalPoints = rewards.getTotalPoints(memberId);

        Level nextLevel = levels.findAllByOrderByLevelNumberAsc().stream()
                .filter(level -> level.getLevelNumber() > currentLevel.getLevelNumber())
                .findFirst()
                .orElse(null);

        Integer pointsToNextLevel = nextLevel == null ? null : nextLevel.getMinPoints() - totalPoints;

        return new MemberProfileResponse(
                member.getNickname(),
                member.getImgProfile(),
                currentLevel.getLevelNumber(),
                currentLevel.getName(),
                totalPoints,
                nextLevel == null ? null : nextLevel.getName(),
                pointsToNextLevel);
    }

    /**
     * 내가 쓴 사연 개수 조회하기
     */
    public MyPollCountResponse getMyPollCount(long memberId) {
        return MyPollCountResponse.from(members.countPublicPollsByAuthorId(memberId));
    }

    /**
     * 내 이미지 바꾸기
     */
    @Transactional
    public ChangeProfileImageResponse changeProfileImage(long memberId, ChangeProfileImageRequest request) {

        Member member = members.findByIdForSessionUpdate(memberId)
                .orElseThrow(() -> new IllegalStateException("회원을 찾을 수 없습니다."));
        member.changeProfileImage(request.imgProfile());

        return ChangeProfileImageResponse.from(member.getImgProfile());
    }
}
