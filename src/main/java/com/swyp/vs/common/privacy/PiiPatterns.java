package com.swyp.vs.common.privacy;

import java.util.regex.Pattern;

/** 개인 식별 형식(이메일, 카드, 주민등록번호, 전화번호) 탐지와 마스킹. 모듈 사이에서 같은 기준을 쓰도록 한곳에 둔다. */
public final class PiiPatterns {

    public static final String MASK = "[개인정보]";

    private static final Pattern EMAIL = Pattern.compile("[A-Za-z0-9._%+-]{1,64}@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");
    private static final Pattern CARD =
            Pattern.compile("(?<!\\d)(?:(?:\\d{4}[- ]?){3}\\d{4}|3[47]\\d{2}[- ]?\\d{6}[- ]?\\d{5})(?!\\d)");
    private static final Pattern RESIDENT_NUMBER = Pattern.compile("(?<!\\d)\\d{6}[- ]?[1-8]\\d{6}(?!\\d)");
    private static final Pattern PHONE = Pattern.compile(
            "(?<!\\d)(?:\\+82[- .]?1[016789]|01[016789]|0507|070|0[2-6]\\d?)[- .]?\\d{3,4}[- .]?\\d{4}(?!\\d)");

    // 카드, 주민등록번호, 전화번호 순서가 달라지면 같은 숫자열을 다른 형식으로 먼저 가릴 수 있다.
    private static final Pattern[] ALL = {EMAIL, CARD, RESIDENT_NUMBER, PHONE};

    private PiiPatterns() {}

    public static boolean containsPii(String text) {
        for (Pattern pattern : ALL) {
            if (pattern.matcher(text).find()) {
                return true;
            }
        }
        return false;
    }

    public static String mask(String text) {
        String masked = text;
        for (Pattern pattern : ALL) {
            masked = pattern.matcher(masked).replaceAll(MASK);
        }
        return masked;
    }
}
