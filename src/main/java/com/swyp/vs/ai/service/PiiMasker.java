package com.swyp.vs.ai.service;

import java.util.regex.Pattern;

/** 외부로 보내기 전에 개인 식별 형식을 가린다. */
final class PiiMasker {

    private static final String MASK = "[개인정보]";

    private static final Pattern EMAIL = Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");
    private static final Pattern CARD =
            Pattern.compile("(?<!\\d)(?:(?:\\d{4}[- ]?){3}\\d{4}|3[47]\\d{2}[- ]?\\d{6}[- ]?\\d{5})(?!\\d)");
    private static final Pattern RESIDENT_NUMBER = Pattern.compile("(?<!\\d)\\d{6}[- ]?[1-8]\\d{6}(?!\\d)");
    private static final Pattern PHONE = Pattern.compile(
            "(?<!\\d)(?:\\+82[- .]?1[016789]|01[016789]|0507|070|0[2-6]\\d?)[- .]?\\d{3,4}[- .]?\\d{4}(?!\\d)");

    private PiiMasker() {}

    static String mask(String text) {
        String masked = text;
        for (Pattern pattern : new Pattern[] {EMAIL, CARD, RESIDENT_NUMBER, PHONE}) {
            masked = pattern.matcher(masked).replaceAll(MASK);
        }
        return masked;
    }
}
