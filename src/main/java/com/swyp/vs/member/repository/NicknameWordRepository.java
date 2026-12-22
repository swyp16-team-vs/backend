package com.swyp.vs.member.repository;

import com.swyp.vs.member.domain.NicknameWord;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface NicknameWordRepository extends Repository<NicknameWord, Long> {

    List<NicknameWord> findAllByType(NicknameWord.Type type);

    boolean existsByType(NicknameWord.Type type);

    // 랜덤으로 닉네임 하나 뽑기
    @Query(value = """
                    SELECT CONCAT(adjective.word, ' ', animal.word)
                    FROM nickname_word adjective
                    CROSS JOIN nickname_word animal
                    WHERE adjective.type = 'ADJECTIVE'
                      AND animal.type = 'ANIMAL'
                      AND NOT EXISTS (
                          SELECT 1
                          FROM `member` m
                          WHERE m.nickname = CONCAT(adjective.word, ' ', animal.word)
                      )
                    ORDER BY RAND()
                    LIMIT 1
                    """, nativeQuery = true)
    Optional<String> findRandomAvailableNickname();

    // 등록된 형용사와 동물의 조합인지 확인한다.
    @Query(value = """
        SELECT COUNT(*)
        FROM nickname_word adjective CROSS JOIN nickname_word animal
        WHERE adjective.type = 'ADJECTIVE'
        AND animal.type = 'ANIMAL'
        AND CAST(CONCAT(adjective.word, ' ', animal.word) AS BINARY) = CAST(:nickname AS BINARY)
        """, nativeQuery = true)
    long countMatchingNickname(@Param("nickname") String nickname);

    // 변경 대상이 되는 닉네임에 lock 을 건다.
    @Query(value = """
        SELECT nickname
        FROM nickname_guard
        WHERE nickname = :nickname
        FOR UPDATE
""", nativeQuery = true)
    Optional<String> lockNicknameGuard(@Param("nickname") String nickname);
}
