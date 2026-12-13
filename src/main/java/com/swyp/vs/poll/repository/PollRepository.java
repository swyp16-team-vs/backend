package com.swyp.vs.poll.repository;

import com.swyp.vs.poll.domain.Poll;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PollRepository extends JpaRepository<Poll, Long> {

    Optional<Poll> findBySlug(String slug);
}
