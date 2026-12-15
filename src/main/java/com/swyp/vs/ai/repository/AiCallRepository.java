package com.swyp.vs.ai.repository;

import com.swyp.vs.ai.domain.AiCall;
import com.swyp.vs.ai.domain.AiCallStatus;
import com.swyp.vs.ai.domain.AiCallType;
import java.time.Instant;
import java.util.Collection;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AiCallRepository extends JpaRepository<AiCall, Long> {

    long countByMemberIdAndTypeAndStatusInAndRequestedAtGreaterThanEqual(
            long memberId, AiCallType type, Collection<AiCallStatus> statuses, Instant from);
}
