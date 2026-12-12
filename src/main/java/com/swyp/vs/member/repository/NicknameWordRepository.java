package com.swyp.vs.member.repository;

import com.swyp.vs.member.domain.NicknameWord;
import java.util.List;
import org.springframework.data.repository.Repository;

public interface NicknameWordRepository extends Repository<NicknameWord, Long> {

    List<NicknameWord> findAllByType(NicknameWord.Type type);
}
