package com.swyp.vs.member.domain;

import com.swyp.vs.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.DynamicUpdate;

@Getter
@Entity
@DynamicUpdate
@Table(name = "`member`")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Member extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "kakao_subject", length = 191, nullable = false)
    private String kakaoSubject;

    @Column(name = "nickname", length = 81, nullable = false)
    private String nickname;

    @Column(name = "device_id", nullable = false)
    private Long deviceId;

    @Column(name = "level_id", nullable = false)
    private Long levelId;

    @Column(name = "img_profile", nullable = false)
    private int imgProfile;

    @Column(name = "first_bonus_eligible", nullable = false)
    private boolean firstBonusEligible = true;

    /**
     * 카카오 식별값과 초기 프로필로 회원을 만든다.
     * 재가입 제한이 확인되면 저장 전에 첫 보너스를 차단한다.
     */
    public Member(String kakaoSubject, String nickname, Long deviceId, Long levelId, int imgProfile) {

        this.kakaoSubject = kakaoSubject;
        this.nickname = nickname;
        this.deviceId = deviceId;
        this.levelId = levelId;
        this.imgProfile = imgProfile;
    }

    // 첫행동 보너스 지급이 차단된 경우
    public void restrictFirstBonus() {
        firstBonusEligible = false;
    }

    // 회원의 닉네임을 변경한다.
    public void changeNickname(String nickname) {
        this.nickname = nickname;
    }

    // 이미지 바꾸기
    public void changeProfileImage(int profileImage) {
        this.imgProfile = profileImage;
    }
}
