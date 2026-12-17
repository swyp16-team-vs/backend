package com.swyp.vs.poll.repository;

import com.swyp.vs.poll.domain.ReasonOption;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface ReasonOptionRepository extends JpaRepository<ReasonOption, Long> {

    List<ReasonOption> findByPollIdOrderBySideAscDisplayOrderAsc(Long pollId);

    /** 이유 선택지를 교체하기 전에 지운다. 바로 실행되므로 같은 순서 번호로 다시 넣을 수 있다. */
    @Modifying(clearAutomatically = false, flushAutomatically = true)
    @Query("delete from ReasonOption r where r.poll.id = :pollId")
    int deleteByPollId(Long pollId);
}
