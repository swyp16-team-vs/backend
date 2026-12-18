package com.swyp.vs.common.id;

import java.security.SecureRandom;
import java.util.Base64;

// public ID 를 만드는 함수
// poll, reasonOption, otherOpinion 등에서 사용
/**128 bit 난수를 URL에 제공할 수 있는 22자 공개 식별자로 변환한다.**/
public final class RandomIds {

    private static final SecureRandom RANDOM = new SecureRandom();

    private RandomIds() {}

    public static String generate() {
        byte[] bytes = new byte[16];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
