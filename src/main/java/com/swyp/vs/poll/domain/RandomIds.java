package com.swyp.vs.poll.domain;

import java.security.SecureRandom;
import java.util.Base64;

/** 외부에 노출하는 식별자(slug, publicId). 128비트 난수를 URL에 쓸 수 있는 22자로 만든다. */
final class RandomIds {

    private static final SecureRandom RANDOM = new SecureRandom();

    private RandomIds() {}

    static String generate() {
        byte[] bytes = new byte[16];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
