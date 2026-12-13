package com.swyp.vs.member.domain;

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
@Table(name = "`level`")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Level {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "level_number", nullable = false)
    private int levelNumber;

    @Column(name = "name", length = 80, nullable = false)
    private String name;

    @Column(name = "short_name", length = 40, nullable = false)
    private String shortName;

    @Column(name = "min_points", nullable = false)
    private int minPoints; // 해당 레벨을 달성하기 위한 최소 포인트

    @Column(name = "image_id", nullable = false)
    private Long imageId;
}
