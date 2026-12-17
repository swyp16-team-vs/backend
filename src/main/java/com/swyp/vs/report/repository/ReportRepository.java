package com.swyp.vs.report.repository;

import com.swyp.vs.report.domain.Report;
import com.swyp.vs.report.domain.ReportTargetType;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ReportRepository extends JpaRepository<Report, Long> {

    Optional<Report> findByTargetTypeAndTargetIdAndDeviceId(ReportTargetType targetType, Long targetId, Long deviceId);

    Optional<Report> findByTargetTypeAndTargetIdAndMemberId(ReportTargetType targetType, Long targetId, Long memberId);

    /** @param since 마지막 운영자 결정 시각. 결정한 적이 없으면 null이고 모든 신고를 센다 */
    @Query("""
            select count(r)
            from Report r
            where r.targetType = :targetType
              and r.targetId = :targetId
              and (:since is null or r.createdAt > :since)
            """)
    long countSince(ReportTargetType targetType, Long targetId, Instant since);
}
