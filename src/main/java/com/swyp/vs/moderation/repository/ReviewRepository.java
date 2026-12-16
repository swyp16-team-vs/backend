package com.swyp.vs.moderation.repository;

import com.swyp.vs.moderation.domain.Review;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReviewRepository extends JpaRepository<Review, Long> {}
