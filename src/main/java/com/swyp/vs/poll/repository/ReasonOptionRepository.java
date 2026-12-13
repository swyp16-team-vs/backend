package com.swyp.vs.poll.repository;

import com.swyp.vs.poll.domain.ReasonOption;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReasonOptionRepository extends JpaRepository<ReasonOption, Long> {

    List<ReasonOption> findByPollIdOrderBySideAscDisplayOrderAsc(Long pollId);
}
