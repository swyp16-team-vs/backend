package com.swyp.vs.poll.domain;

/** 사연 문구 비교. 공백과 줄바꿈만 다른 문구는 같은 값으로 본다. */
public final class PollText {

    private PollText() {}

    public static boolean same(String a, String b) {
        return normalize(a).equals(normalize(b));
    }

    static String normalize(String value) {
        return value.replaceAll("(?U)\\s+", " ").strip();
    }
}
