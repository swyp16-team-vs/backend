package com.swyp.vs.activity.repository;

import com.swyp.vs.activity.domain.ServerEvent;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ServerEventRepository extends JpaRepository<ServerEvent, Long> {

    Optional<ServerEvent> findByIdempotencyKey(String idempotencyKey);
}
