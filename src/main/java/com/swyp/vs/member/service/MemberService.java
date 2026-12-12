package com.swyp.vs.member.service;

import com.swyp.vs.member.MemberQuery;
import com.swyp.vs.member.domain.Consent;
import com.swyp.vs.member.domain.Member;
import com.swyp.vs.member.repository.ConsentRepository;
import com.swyp.vs.member.repository.ImageAssetRepository;
import com.swyp.vs.member.repository.LevelRepository;
import com.swyp.vs.member.repository.MemberRepository;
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
    private static final String DEFAULT_PROFILE_OBJECT_KEY = "profiles/default.png";

    private final MemberRepository members;
    private final ConsentRepository consents;
    private final LevelRepository levels;
    private final ImageAssetRepository imageAssets;
    private final NicknameGenerator nicknameGenerator;

    @Override
    public Optional<Account> findByKakaoSubject(String subject) {
        return members.findByKakaoSubject(subject).map(member -> new Account(member.getId(), member.getNickname()));
    }

    @Override
    @Transactional
    public Account registerKakaoMember(
            String subject, long deviceId, Map<AgreementType, String> versions, Instant now) {

        var level = levels.findByLevelNumber(DEFAULT_LEVEL_NUMBER)
                .orElseThrow(() -> new IllegalStateException("가입 기본 레벨이 없습니다."));

        var profileImage = imageAssets
                .findFirstByObjectKeyOrderByIdAsc(DEFAULT_PROFILE_OBJECT_KEY)
                .orElseThrow(() -> new IllegalStateException("가입 기본 프로필 이미지가 없습니다."));

        String nickname = nicknameGenerator.generateAvailable();
        Member member = members.save(new Member(subject, nickname, deviceId, level.getId(), profileImage.getId()));
        Long memberId = member.getId();
        consents.saveAll(List.of(
                new Consent(memberId, Consent.Kind.MINIMUM_AGE, versions.get(AgreementType.MINIMUM_AGE), now),
                new Consent(memberId, Consent.Kind.TERMS, versions.get(AgreementType.TERMS), now),
                new Consent(memberId, Consent.Kind.PRIVACY, versions.get(AgreementType.PRIVACY), now)));

        return new Account(memberId, member.getNickname());
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean lockForSessionChange(long memberId) {
        return members.findByIdForSessionUpdate(memberId).isPresent();
    }

    /**
     * 회원 ID에 해당하는 계정이 존재하는지 조회한다.
     */
    @Override
    public boolean existsById(long memberId) {
        return members.existsById(memberId);
    }
}
