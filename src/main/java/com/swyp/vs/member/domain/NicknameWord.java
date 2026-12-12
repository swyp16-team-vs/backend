package com.swyp.vs.member.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Getter
@Entity
@Table(name = "nickname_word")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class NicknameWord {

    public enum Type {
        ADJECTIVE,
        ANIMAL
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "`type`", length = 16, nullable = false)
    private Type type; // ADJECTIVE //ANIMAL

    @Column(name = "word", length = 40, nullable = false)
    private String word; // 공정한 //햄스터
}
