package com.swyp.vs.auth.service.cookies;

import java.time.Duration;
import org.springframework.http.ResponseCookie;

/**
 * SET-COOKIE 헤더에 넣을 문자열(refresh_token)
 * HttpOnly, SameSite=Lax, Secure
 */
public final class AuthCookies {

    private AuthCookies() {}

    public static String cookie(String name, String value, String path, Duration maxAge) {
        return ResponseCookie.from(name, value)
                .path(path)
                .maxAge(maxAge)
                .httpOnly(true)
                .secure(true)
                .sameSite("Lax")
                .build()
                .toString();
    }
}
