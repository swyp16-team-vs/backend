package com.swyp.vs.member.service;

import com.swyp.vs.member.domain.NicknameWord;
import com.swyp.vs.member.repository.NicknameWordRepository;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class NicknameGenerator {

    private final NicknameWordRepository nicknameWords;

    /**
     * 회원가입 시 사용 가능한 닉네임을 생성한다.
     */
    public String generateAvailable() {
        return findAvailable().orElseThrow(() -> new IllegalStateException("사용 가능한 닉네임이 없습니다."));
    }

    /**
     * 현재 어떤 회원도 사용하지 않는 랜덤 닉네임을 조회한다.
     */
    public Optional<String> findAvailable() {
        var nickname = nicknameWords.findRandomAvailableNickname();

        if (nickname.isPresent()) {
            return nickname;
        }

        if (!nicknameWords.existsByType(NicknameWord.Type.ADJECTIVE)
                || !nicknameWords.existsByType(NicknameWord.Type.ANIMAL)) {
            throw new IllegalStateException("닉네임 생성에 필요한 단어가 없습니다.");
        }

        return Optional.empty();
    }
}
