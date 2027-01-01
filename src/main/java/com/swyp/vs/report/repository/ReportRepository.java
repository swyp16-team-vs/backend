package com.swyp.vs.report.repository;

import com.swyp.vs.report.domain.Report;
import com.swyp.vs.report.domain.ReportTargetType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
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

    /** 알림에 담을 사유별 건수. {@link #countSince}와 같은 기준으로 센다. */
    @Query("""
            select new com.swyp.vs.report.repository.ReasonCount(r.reason, count(r))
            from Report r
            where r.targetType = :targetType
              and r.targetId = :targetId
              and (:since is null or r.createdAt > :since)
            group by r.reason
            """)
    List<ReasonCount> countByReasonSince(ReportTargetType targetType, Long targetId, Instant since);

    /** 파기 대상. id 순으로 찾아 오래된 신고부터 지운다. */
    @Query("select r.id from Report r where r.createdAt <= :cutoff order by r.id")
    List<Long> findIdsCreatedUntil(Instant cutoff, Limit limit);
}
