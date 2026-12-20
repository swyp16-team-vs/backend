package com.swyp.vs.reward.repository;

import com.swyp.vs.reward.domain.Badge;
import java.util.List;
import org.springframework.data.repository.Repository;

public interface BadgeRepository extends Repository<Badge, Long> {

    List<Badge> findAllByOrderByIdAsc();
}
