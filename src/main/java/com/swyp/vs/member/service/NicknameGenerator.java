package com.swyp.vs.member.service;

import com.swyp.vs.member.domain.NicknameWord;
import com.swyp.vs.member.repository.MemberRepository;
import com.swyp.vs.member.repository.NicknameWordRepository;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class NicknameGenerator {

    private final NicknameWordRepository nicknameWords;
    private final MemberRepository members;

    public String generateAvailable() {
        var adjectives = nicknameWords.findAllByType(NicknameWord.Type.ADJECTIVE);
        var animals = nicknameWords.findAllByType(NicknameWord.Type.ANIMAL);

        if (adjectives.isEmpty() || animals.isEmpty()) {
            throw new IllegalStateException("닉네임 생성에 필요한 단어가 없습니다.");
        }

        List<String> candidates = new ArrayList<>();
        for (var adjective : adjectives) {
            for (var animal : animals) {
                candidates.add(adjective.getWord() + " " + animal.getWord());
            }
        }
        Collections.shuffle(candidates);

        for (String candidate : candidates) {
            if (!members.existsByNickname(candidate)) {
                return candidate;
            }
        }

        throw new IllegalStateException("사용 가능한 닉네임이 없습니다.");
    }
}
