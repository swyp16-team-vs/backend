package com.swyp.vs.report.domain;

import java.util.Set;

/** 신고 사유. 대상 유형마다 고를 수 있는 사유가 다르다. DB CHECK 제약과 같은 조합이다. */
public enum ReportReason {
    RIGHTS_VIOLATION(Set.of(ReportTargetType.POLL)),
    PROHIBITED_TOPIC(Set.of(ReportTargetType.POLL)),
    HATE_SPEECH(Set.of(ReportTargetType.POLL)),
    PRIVACY_EXPOSURE(Set.of(ReportTargetType.POLL, ReportTargetType.OPINION)),
    MEANINGLESS_CONTENT(Set.of(ReportTargetType.POLL)),
    ABUSIVE_LANGUAGE(Set.of(ReportTargetType.OPINION)),
    SPAM(Set.of(ReportTargetType.OPINION)),
    OFF_TOPIC(Set.of(ReportTargetType.OPINION));

    private final Set<ReportTargetType> targets;

    ReportReason(Set<ReportTargetType> targets) {
        this.targets = targets;
    }

    public boolean allows(ReportTargetType targetType) {
        return targets.contains(targetType);
    }
}
