package com.swyp.vs.common.notification;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** @param slackWebhookUrl 비어 있으면 알림을 보내지 않는다. */
@ConfigurationProperties(prefix = "vs.alert")
public record AlertProperties(
        String slackWebhookUrl, @DefaultValue("PT3S") Duration timeout) {

    /** 웹훅 주소 자체가 비밀값이라 로그에 남지 않게 한다. */
    @Override
    public String toString() {
        return "AlertProperties[configured=" + (slackWebhookUrl != null && !slackWebhookUrl.isBlank()) + "]";
    }
}
