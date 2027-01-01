package com.swyp.vs.ai.repository;

import com.swyp.vs.ai.domain.AiCall;
import com.swyp.vs.ai.domain.AiCallStatus;
import com.swyp.vs.ai.domain.AiCallType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface AiCallRepository extends JpaRepository<AiCall, Long> {

    @Query("""
            select count(c) from AiCall c
            where c.memberId = :memberId and c.type = :type
              and c.status in :statuses and c.requestedAt >= :from
            """)
    long countSince(long memberId, AiCallType type, Collection<AiCallStatus> statuses, Instant from);

    /** 직전 전체 생성 결과. 입력 해시는 전체 생성에만 있다. */
    Optional<AiCall> findFirstByMemberIdAndTypeAndStatusAndInputHashIsNotNullOrderByRequestedAtDescIdDesc(
            long memberId, AiCallType type, AiCallStatus status);

    /** 파기 대상. id 순으로 찾아 오래된 기록부터 지운다. */
    @Query("select c.id from AiCall c where c.requestedAt <= :cutoff order by c.id")
    List<Long> findIdsRequestedUntil(Instant cutoff, Limit limit);
}
