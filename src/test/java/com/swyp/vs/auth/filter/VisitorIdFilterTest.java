package com.swyp.vs.auth.filter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.swyp.vs.auth.controller.VisitorDeviceArgumentResolver;
import com.swyp.vs.auth.service.VisitorDevices;
import com.swyp.vs.common.auth.VisitorContext;
import jakarta.servlet.http.Cookie;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.request.ServletWebRequest;

class VisitorIdFilterTest {
    private final VisitorDevices visitors = mock(VisitorDevices.class);
    private final VisitorIdFilter filter = new VisitorIdFilter(visitors);

    @ParameterizedTest
    @CsvSource({
        "GET,/polls",
        "GET,/polls/story",
        "GET,/polls/story/next",
        "GET,/polls/story/result",
        "GET,/polls/story/result/other-opinions",
        "GET,/auth/kakao/start",
        "POST,/polls",
        "POST,/reports",
        "POST,/moderation/text-checks",
        "POST,/polls/story/votes",
        "POST,/polls/story/passes",
        "POST,/polls/story/share-tokens"
    })
    void 적용_경로에서_같은_기기를_전달하고_쿠키를_10일_갱신한다(String method, String path) throws Exception {
        var request = new MockHttpServletRequest(method, "/app/api/v1" + path);
        request.setContextPath("/app");
        request.setCookies(new Cookie("visitor_id", "existing"));
        var response = new MockHttpServletResponse();

        when(visitors.findExistingDeviceId("existing")).thenReturn(Optional.of(7L));

        filter.doFilter(
                request,
                response,
                (req, res) ->
                        assertThat(req.getAttribute(VisitorContext.ATTRIBUTE)).isEqualTo(new VisitorContext(7L, true)));

        assertThat(response.getHeader("Set-Cookie"))
                .contains("visitor_id=existing", "Max-Age=864000", "HttpOnly", "Secure", "SameSite=Lax", "Path=/");
        assertThat(response.getHeader("X-Experiment-Group")).isEqualTo("B");
    }

    @ParameterizedTest
    @CsvSource({"1,B", "2,A", "7,B", "10,A"})
    void 실험_그룹은_기기_id_홀짝으로_정한다(long deviceId, String group) {
        assertThat(VisitorIdFilter.experimentGroup(deviceId)).isEqualTo(group);
    }

    @ParameterizedTest
    @CsvSource({
        "GET,/api/v1/polls/story/preview",
        "POST,/api/v1/auth/kakao/unlink-webhook",
        "GET,/api/v1/auth/kakao/callback",
        "POST,/api/v1/auth/kakao/signup",
        "POST,/api/v1/auth/logout",
        "POST,/api/v1/auth/refresh",
        "GET,/actuator/health",
        "OPTIONS,/api/v1/polls"
    })
    void 제외_경로는_기기와_쿠키를_생성하지_않는다(String method, String path) throws Exception {
        var request = new MockHttpServletRequest(method, path);
        var response = new MockHttpServletResponse();
        filter.doFilter(
                request,
                response,
                (req, res) ->
                        assertThat(req.getAttribute(VisitorContext.ATTRIBUTE)).isNull());
        verifyNoInteractions(visitors);
        assertThat(response.getHeader("Set-Cookie")).isNull();
        assertThat(response.getHeader("X-Experiment-Group")).isNull();
    }

    @Test
    void 쿠키_없는_사연_등록도_작성_기기를_한_번만_확보한다() throws Exception {
        var request = new MockHttpServletRequest("POST", "/api/v1/polls");
        var response = new MockHttpServletResponse();
        var resolver = new VisitorDeviceArgumentResolver();
        when(visitors.findOrCreate(anyString())).thenReturn(7L);

        filter.doFilter(request, response, (req, res) -> {
            assertThat(req.getAttribute(VisitorContext.ATTRIBUTE)).isEqualTo(new VisitorContext(7L, false));

            var webRequest = new ServletWebRequest(request);
            assertThat(resolver.resolveArgument(null, null, webRequest, null)).isEqualTo(7L);
        });

        var cookie = response.getCookie("visitor_id");
        assertThat(cookie).isNotNull();
        verify(visitors).findOrCreate(cookie.getValue());
        verify(visitors).findExistingDeviceId(null);
        verifyNoMoreInteractions(visitors);
    }
}
