package com.swyp.vs.poll;

import java.time.Instant;

/**
 * 다른 도메인의 권한 판단에 필요한 값. id는 내부 참조용이며 응답에 넣지 않는다.
 *
 * @param judgeType BINARY, SCALE
 * @param visibility PUBLIC, PENDING, HIDDEN, DELETED
 */
public record PollSummary(
        Long id, Long authorId, Long authorDeviceId, String judgeType, String visibility, Instant expiresAt) {}
