package com.swyp.vs.moderation.service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * 사전 단어가 정규화한 문장 안에 있는지 본다. 정규화는 호환 분해(NFKD) 후 소문자로 바꾸고 글자가 아닌 문자(공백, 기호, 숫자)를 지운다. 그래서 "시 발",
 * "시.발", "ㅅㅂ" 같은 변형도 잡는다.
 *
 * <p>띄어 쓴 욕설은 일치 구간이 어절의 처음과 끝에 맞을 때만 잡는다. 그래야 "다시 발송" 같은 정상 문장이 걸리지 않는다. 대신 띄어 쓰고 뒤에 말을 붙인 "씨 발놈"은 놓친다.
 *
 * <p>일상어와 겹치는 단어는 사전의 제외 목록(`!`)에 두는데, 제외는 공백으로 나뉜 한 덩어리 안에서만 한다. 문장 전체에서 지우면 "시발 점심"처럼 띄어 쓴 욕설이
 * 제외 단어와 이어 붙어 함께 사라진다. 제외 목록에는 욕설에 붙여 쓰는 말(예: 병신년아)을 넣지 않는다.
 *
 * <p>검사한 문장은 저장하거나 로그에 남기지 않는다.
 */
@Component
public class DictionaryProfanityDetector implements ProfanityDetector {

    private static final String RESOURCE = "moderation/profanity.txt";

    private final List<String> words;
    private final List<String> allowed;

    public DictionaryProfanityDetector() {
        List<String> words = new ArrayList<>();
        List<String> allowed = new ArrayList<>();
        try (var reader = new BufferedReader(
                new InputStreamReader(new ClassPathResource(RESOURCE).getInputStream(), StandardCharsets.UTF_8))) {
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                String entry = line.strip();
                if (entry.isEmpty() || entry.startsWith("#")) {
                    continue;
                }
                if (entry.startsWith("!")) {
                    allowed.add(normalize(entry.substring(1)));
                } else {
                    words.add(normalize(entry));
                }
            }
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
        this.words = List.copyOf(words);
        this.allowed = List.copyOf(allowed);
    }

    @Override
    public boolean detect(String text) {
        StringBuilder joined = new StringBuilder(text.length());
        List<String> chunks = new ArrayList<>();
        Set<Integer> boundaries = new HashSet<>();
        boundaries.add(0);
        for (String chunk : text.split("\\s+")) {
            String normalized = normalize(chunk);
            for (String allow : allowed) {
                normalized = normalized.replace(allow, "");
            }
            chunks.add(normalized);
            joined.append(normalized);
            boundaries.add(joined.length());
        }
        for (String word : words) {
            if (word.isEmpty()) {
                continue;
            }
            if (chunks.stream().anyMatch(chunk -> chunk.contains(word))
                    || spacedOut(joined.toString(), word, boundaries)) {
                return true;
            }
        }
        return false;
    }

    /** 여러 덩어리에 걸친 일치는 덩어리의 처음에서 시작해 끝에서 끝날 때만 띄어 쓴 욕설로 본다. */
    private static boolean spacedOut(String joined, String word, Set<Integer> boundaries) {
        for (int from = joined.indexOf(word); from >= 0; from = joined.indexOf(word, from + 1)) {
            if (boundaries.contains(from) && boundaries.contains(from + word.length())) {
                return true;
            }
        }
        return false;
    }

    static String normalize(String text) {
        String decomposed = Normalizer.normalize(text, Normalizer.Form.NFKD).toLowerCase(Locale.ROOT);
        StringBuilder letters = new StringBuilder(decomposed.length());
        decomposed.codePoints().filter(Character::isLetter).forEach(letters::appendCodePoint);
        return letters.toString();
    }
}
