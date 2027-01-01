package com.swyp.vs.poll.repository;

import com.swyp.vs.poll.domain.Category;
import com.swyp.vs.poll.domain.Poll;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface PollRepository extends JpaRepository<Poll, Long> {
    // 내가 쓴 사연 개수
    int countPublicPollsByAuthorId(long memberId);

    Optional<Poll> findBySlug(String slug);

    /** 삭제나 숨김과 관계없이 센다. 지워서 하루 상한을 되돌릴 수 없다. */
    long countByAuthorIdAndCreatedAtGreaterThanEqual(Long authorId, Instant from);

    /**
     * (createdAt, id)가 기준보다 앞선 공개 사연을 최신순으로 조회한다.
     * 제외 조건(excludedIds, memberId, deviceId)은 건수 조회와 같아야 목록과 건수가 맞는다.
     */
    @Query("""
            select p from Poll p
            where p.visibility = com.swyp.vs.poll.domain.Visibility.PUBLIC
              and p.category in :categories
              and p.expiresAt > :expiresAfter
              and p.id not in :excludedIds
              and (:memberId is null or p.authorId is null or p.authorId <> :memberId)
              and (:deviceId is null or p.authorDeviceId is null or p.authorDeviceId <> :deviceId)
              and (p.createdAt < :createdAt or (p.createdAt = :createdAt and p.id < :id))
            order by p.createdAt desc, p.id desc
            """)
    List<Poll> findPublicPage(
            Collection<Category> categories,
            Instant expiresAfter,
            Collection<Long> excludedIds,
            Long memberId,
            Long deviceId,
            Instant createdAt,
            Long id,
            Limit limit);

    @Query("""
            select count(p) from Poll p
            where p.visibility = com.swyp.vs.poll.domain.Visibility.PUBLIC
              and p.category in :categories
              and p.expiresAt > :expiresAfter
              and p.id not in :excludedIds
              and (:memberId is null or p.authorId is null or p.authorId <> :memberId)
              and (:deviceId is null or p.authorDeviceId is null or p.authorDeviceId <> :deviceId)
            """)
    long countPublic(
            Collection<Category> categories,
            Instant expiresAfter,
            Collection<Long> excludedIds,
            Long memberId,
            Long deviceId);

    @Query("""
            select new com.swyp.vs.poll.repository.CategoryCount(p.category, count(p)) from Poll p
            where p.visibility = com.swyp.vs.poll.domain.Visibility.PUBLIC
              and p.expiresAt > :expiresAfter
              and p.id not in :excludedIds
              and (:memberId is null or p.authorId is null or p.authorId <> :memberId)
              and (:deviceId is null or p.authorDeviceId is null or p.authorDeviceId <> :deviceId)
            group by p.category
            """)
    List<CategoryCount> countPublicByCategory(
            Instant expiresAfter, Collection<Long> excludedIds, Long memberId, Long deviceId);

    /** 같은 카테고리, 다른 카테고리, 패스한 사연 순이며 각 단계 안에서는 최신순이다. */
    @Query("""
            select p from Poll p
            where p.visibility = com.swyp.vs.poll.domain.Visibility.PUBLIC
              and p.expiresAt > :now
              and p.id not in :excludedIds
              and (:memberId is null or p.authorId is null or p.authorId <> :memberId)
              and (:deviceId is null or p.authorDeviceId is null or p.authorDeviceId <> :deviceId)
            order by case when p.id in :passedIds then 2 when p.category = :category then 0 else 1 end,
                     p.createdAt desc, p.id desc
            """)
    List<Poll> findNextCandidates(
            Instant now,
            Collection<Long> excludedIds,
            Collection<Long> passedIds,
            Category category,
            Long memberId,
            Long deviceId,
            Limit limit);

    /** 삭제되지 않은 내 사연 중 마감 시각이 (expiresAfter, expiresUntil] 안인 것을 최신순으로 조회한다. */
    @Query("""
            select p from Poll p
            where p.authorId = :authorId
              and p.visibility <> com.swyp.vs.poll.domain.Visibility.DELETED
              and p.expiresAt > :expiresAfter
              and p.expiresAt <= :expiresUntil
            order by p.createdAt desc, p.id desc
            """)
    Page<Poll> findMine(Long authorId, Instant expiresAfter, Instant expiresUntil, Pageable pageable);

    /** 삭제되지 않은 내 사연 전체의 진행 중, 마감 건수. 숨김과 검수 대기도 센다. */
    @Query("""
            select new com.swyp.vs.poll.repository.MyPollCounts(
                coalesce(sum(case when p.expiresAt > :now then 1 else 0 end), 0),
                coalesce(sum(case when p.expiresAt <= :now then 1 else 0 end), 0))
            from Poll p
            where p.authorId = :authorId
              and p.visibility <> com.swyp.vs.poll.domain.Visibility.DELETED
            """)
    MyPollCounts countMine(Long authorId, Instant now);

    /** 같은 사연에 대한 동시 요청을 순서대로 처리한다. 사연 행을 먼저, 판결 행을 나중에 잠근다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Poll p where p.slug = :slug")
    Optional<Poll> findBySlugForUpdate(String slug);

    @Query("""
            select p.id from Poll p
            where p.finalizedAt is null and p.expiresAt <= :cutoff
            order by p.expiresAt asc, p.id asc
            """)
    List<Long> findFinalizationCandidates(Instant cutoff, Limit limit);

    @Query("select p.id from Poll p where p.id in :pollIds and p.expiresAt <= :cutoff")
    List<Long> findExpiredIds(Collection<Long> pollIds, Instant cutoff);

    @Modifying(flushAutomatically = true)
    @Query("update Poll p set p.finalizedAt = :now where p.id = :pollId and p.finalizedAt is null")
    int markFinalized(long pollId, Instant now);
}
