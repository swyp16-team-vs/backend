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

@Getter
@Entity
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

    @Column(name = "image_id", nullable = false)
    private Long imageId;

    public Member(String kakaoSubject, String nickname, Long deviceId, Long levelId, Long imageId) {
        this.kakaoSubject = kakaoSubject;
        this.nickname = nickname;
        this.deviceId = deviceId;
        this.levelId = levelId;
        this.imageId = imageId;
    }

    // 회원의 닉네임을 변경한다.
    public void changeNickname(String nickname) {
        this.nickname = nickname;
    }
}
