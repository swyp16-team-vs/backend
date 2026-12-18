package com.swyp.vs.vote.exception;

import com.swyp.vs.common.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@RequiredArgsConstructor
public enum VoteErrorCode implements ErrorCode {
    VOTE_INVALID_REQUEST(HttpStatus.BAD_REQUEST, "투표 입력값을 확인해 주세요."),
    VOTE_VOTER_KEY_REQUIRED(HttpStatus.BAD_REQUEST, "기기 식별 쿠키가 필요해요."),
    VOTE_OWN_POLL(HttpStatus.FORBIDDEN, "본인이 작성한 사연에는 투표할 수 없어요."),
    VOTE_ALREADY_EXISTS(HttpStatus.CONFLICT, "이미 판결한 사연이에요."),
    VOTE_POLL_CLOSED(HttpStatus.CONFLICT, "판결이 마감됐어요."),
    VOTE_OTHER_OPINION_REJECTED(HttpStatus.valueOf(422), "기타 의견을 수정해 주세요."),
    VOTE_SUBMISSION_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "잠시 후 다시 시도해 주세요."),
    VOTE_PASS_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "패스를 저장할 수 없어요."),
    VOTE_RESULT_NOT_AVAILABLE(HttpStatus.FORBIDDEN, "판결을 마치면 결과를 볼 수 있어요."),
    VOTE_OTHER_OPINIONS_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "기타 의견을 조회할 수 없어요."),
    VOTE_RESULT_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "잠시 후 다시 시도해 주세요."),
    VOTE_OTHER_OPINIONS_INVALID_QUERY(HttpStatus.BAD_REQUEST, "유효하지 않은 기타 의견 커서예요."),
    ;

    private final HttpStatus status;
    private final String message;

    @Override
    public HttpStatus status() {
        return status;
    }

    @Override
    public String message() {
        return message;
    }
}
