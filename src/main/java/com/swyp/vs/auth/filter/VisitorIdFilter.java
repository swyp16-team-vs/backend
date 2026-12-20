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
    /** 첫 판결 힌트 실험 그룹. A는 힌트 표시, B는 힌트 없음. */
    public static final String EXPERIMENT_GROUP_HEADER = "X-Experiment-Group";

    private static final String COOKIE = "visitor_id";
    private static final String LOGIN_START = "/api/v1/auth/kakao/start";
    private static final Duration TTL = Duration.ofDays(10);
    private final VisitorDevices visitors;

    // 공개 API와 작성 기기가 필요한 사연 등록에 적용한다.
    // 등록 권한은 @LoginUser가 별도로 검증한다.
    // Next 서버의 캐시 가능한 preview, 카카오 웹훅, 콜백·가입, refresh/logout, 오늘 투표 수 조회, 헬스 체크는 제외한다.
    private static final Map<String, List<PathPattern>> ROUTES = Map.of(
            "GET",
                    paths(
                            "/api/v1/polls",
                            "/api/v1/polls/{slug}",
                            "/api/v1/polls/{slug}/next",
                            "/api/v1/polls/{slug}/result",
                            "/api/v1/polls/{slug}/result/other-opinions",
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

    /** 요청의 visitor_id가 등록된 기기와 일치하면 재사용하고, 그 외에는 새로 발급한다. */
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {

        // cookie에 visitor_id 가 있는지 확인
        var cookie = WebUtils.getCookie(request, COOKIE);
        String requestedVisitorId = cookie == null ? null : cookie.getValue();
        // visitor_id 에 해당하는 device 가 존재하는지 확인
        var existingDeviceId = visitors.findExistingDeviceId(requestedVisitorId);
        boolean hadValidCookie = existingDeviceId.isPresent();
        String visitorId;
        long deviceId;

        if (hadValidCookie) { // 유효한 visitor_id 쿠키가 있다면
            visitorId = requestedVisitorId;
            deviceId = existingDeviceId.orElseThrow();
        } else {
            visitorId = OpaqueTokens.newToken();
            deviceId = visitors.findOrCreate(visitorId);
        }

        request.setAttribute(VisitorContext.ATTRIBUTE, new VisitorContext(deviceId, hadValidCookie));

        request.setAttribute(LOGIN_VISITOR_ID, visitorId);

        response.addHeader(HttpHeaders.SET_COOKIE, AuthCookies.cookie(COOKIE, visitorId, "/", TTL));
        response.setHeader(EXPERIMENT_GROUP_HEADER, experimentGroup(deviceId));
        chain.doFilter(request, response);
    }

    /** 기기 id로 정해 같은 기기는 항상 같은 그룹이다. 서버 이벤트의 device_id로 그룹을 다시 계산할 수 있다. */
    static String experimentGroup(long deviceId) {
        return deviceId % 2 == 0 ? "A" : "B";
    }
}
