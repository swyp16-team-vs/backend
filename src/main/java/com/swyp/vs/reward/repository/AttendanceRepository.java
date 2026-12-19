package com.swyp.vs.reward.repository;

import com.swyp.vs.reward.domain.Attendance;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface AttendanceRepository extends Repository<Attendance, Attendance.Id> {

    boolean existsById(Attendance.Id id);

    /**
     * 이미 있으면 0을 반환한다. 동시 요청이 와도 PK 잠금으로 한 요청만 1을 받는다.
     * JPA save는 중복 시 예외로 트랜잭션을 롤백 전용으로 만들어서 쓰지 않는다.
     */
    @Modifying
    @Query(value = """
            INSERT IGNORE INTO attendance (member_id, kst_date, created_at)
            VALUES (:memberId, :kstDate, :now)
            """, nativeQuery = true)
    int insertIgnore(@Param("memberId") long memberId, @Param("kstDate") LocalDate kstDate, @Param("now") Instant now);

    @Query("""
            select a.id.kstDate from Attendance a
            where a.id.memberId = :memberId and a.id.kstDate between :from and :to
            """)
    List<LocalDate> findDatesBetween(
            @Param("memberId") long memberId, @Param("from") LocalDate from, @Param("to") LocalDate to);
}
