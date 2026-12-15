package com.swyp.vs.member.repository;

import com.swyp.vs.member.domain.Level;
import java.util.List;
import java.util.Optional;
import org.springframework.data.repository.Repository;

public interface LevelRepository extends Repository<Level, Long> {

    Optional<Level> findByLevelNumber(int levelNumber);

    List<Level> findAllByOrderByLevelNumberAsc();

    Optional<Level> findById(Long id);
}
