package com.swyp.vs.auth.filter;

import com.swyp.vs.auth.service.OpaqueTokens;
import com.swyp.vs.auth.service.VisitorDevices;
import com.swyp.vs.auth.service.cookies.AuthCookies;
import com.swyp.vs.common.auth.VisitorContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.server.RequestPath;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.WebUtils;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

@Component
@RequiredArgsConstructor
public class VisitorIdFilter extends OncePerRequestFilter {
    public static final String LOGIN_VISITOR_ID = "com.swyp.vs.auth.loginVisitorId";
    private static final String COOKIE = "visitor_id";
    private static final String LOGIN_START = "/api/v1/auth/kakao/start";
    private static final Duration TTL = Duration.ofDays(10);
    private final VisitorDevices visitors;

    // 공개 API와 작성 기기가 필요한 사연 등록에 적용한다.
    // 등록 권한은 @LoginUser가 별도로 검증한다.
    // Next 서버의 캐시 가능한 preview, 카카오 웹훅, 콜백·가입, refresh/logout, 헬스 체크는 제외한다.
    private static final Map<String, List<PathPattern>> ROUTES = Map.of(
            "GET",
                    paths(
                            "/api/v1/polls",
                            "/api/v1/polls/{slug}",
                            "/api/v1/polls/{slug}/next",
                            "/api/v1/polls/{slug}/result",
                            "/api/v1/polls/{slug}/result/other-opinions",
                            "/api/v1/votes/today",
                            LOGIN_START),
            "POST",
                    paths(
                            "/api/v1/polls",
                            "/api/v1/polls/{slug}/votes",
                            "/api/v1/polls/{slug}/passes",
                            "/api/v1/polls/{slug}/share-tokens",
                            "/api/v1/reports",
                            "/api/v1/moderation/text-checks"));

    private static List<PathPattern> paths(String... patterns) {
        return Stream.of(patterns).map(PathPatternParser.defaultInstance::parse).toList();
    }

    /**요청 메서드와 경로를 보고 필터를 건너뛸지 정한다.**/
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        var path = RequestPath.parse(request.getRequestURI(), request.getContextPath())
                .pathWithinApplication();

        return ROUTES.getOrDefault(request.getMethod(), List.of()).stream().noneMatch(pattern -> pattern.matches(path));
    }

    /**기존 쿠키가 유효하면 그대로 사용, 없거나 형식이 잘못되었으면 새 값을 만든다.**/
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {

        var cookie = WebUtils.getCookie(request, COOKIE);
        boolean hadValidCookie = cookie != null && VisitorDevices.isValid(cookie.getValue());
        String visitorId = hadValidCookie ? cookie.getValue() : OpaqueTokens.newToken(); // visitor_id 조회 OR 새로 생성

        // visitorId로 device 를 저장한다.
        long deviceId = visitors.findOrCreate(visitorId);

        // VisitorContext 에 deviceId hadValidCookie 를 저장한다.
        // hadValidCookie = 브라우저가 이번 요청을 보낼 때 유효한 visitor_id 쿠키를 이미 가지고 있었는가
        // true = 요청에 있던 유효한 쿠키를 재사용 / false = 쿠키가 없거나 형식이 잘못돼 새로 발급
        request.setAttribute(VisitorContext.ATTRIBUTE, new VisitorContext(deviceId, hadValidCookie));

        // 로그인 시작은 응답으로 발급할 값과 정확히 같은 값으로 state를 묶는다.
        // 콜백·가입은 필터 대상에서 제외되므로 실제 브라우저가 보낸 쿠키로만 state와 가입 토큰을 검증한다.
        request.setAttribute(LOGIN_VISITOR_ID, visitorId);

        // 컨트롤러가 첫 투표에 400을 반환하더라도 이 쿠키로 다음 요청을 재시도할 수 있어야 한다.
        response.addHeader(HttpHeaders.SET_COOKIE, AuthCookies.cookie(COOKIE, visitorId, "/", TTL));
        chain.doFilter(request, response);
    }
}
