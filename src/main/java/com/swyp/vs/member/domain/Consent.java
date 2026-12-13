package com.swyp.vs.member.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Getter
@Entity
@Table(name = "consent")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Consent {

    public enum Kind {
        MINIMUM_AGE,
        TERMS,
        PRIVACY
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "member_id", nullable = false)
    private Long memberId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "kind", length = 24, nullable = false)
    private Kind kind;

    @Column(name = "policy_version", length = 40, nullable = false)
    private String policyVersion;

    @Column(name = "accepted_at", nullable = false, updatable = false)
    private Instant acceptedAt;

    public Consent(Long memberId, Kind kind, String policyVersion, Instant acceptedAt) {
        this.memberId = memberId;
        this.kind = kind;
        this.policyVersion = policyVersion;
        this.acceptedAt = acceptedAt;
    }
}
