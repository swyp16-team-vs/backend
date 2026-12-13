package com.swyp.vs.member.repository;

import com.swyp.vs.member.domain.Level;
import java.util.Optional;
import org.springframework.data.repository.Repository;

public interface LevelRepository extends Repository<Level, Long> {
    Optional<Level> findByLevelNumber(int levelNumber);
}
