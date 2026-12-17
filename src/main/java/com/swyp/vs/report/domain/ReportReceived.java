package com.swyp.vs.report.domain;

import java.util.Map;

/**
 * 새 신고를 접수한 트랜잭션 안에서 발행한다. 커밋 뒤 알림을 보낸다. 사연이나 의견 본문은 담지 않는다.
 *
 * @param publicTargetId 사연 slug 또는 기타 의견 publicId
 * @param hideCause 이 신고로 숨겼으면 원인, 아니면 null
 * @param reasonCounts 숨겼을 때 마지막 운영자 결정 이후 사유별 건수. 숨기지 않았으면 빈 값
 */
public record ReportReceived(
        ReportTargetType targetType,
        String publicTargetId,
        ReportReason reason,
        HideCause hideCause,
        Map<ReportReason, Long> reasonCounts) {

    public ReportReceived {
        reasonCounts = Map.copyOf(reasonCounts);
    }

    public enum HideCause {
        RIGHTS_VIOLATION_BY_MEMBER("로그인 권리침해 신고"),
        THRESHOLD("신고 누적");

        private final String description;

        HideCause(String description) {
            this.description = description;
        }

        public String description() {
            return description;
        }
    }
}
