package com.swyp.vs.vote.exception;

import static com.swyp.vs.vote.exception.VoteErrorCode.VOTE_INVALID_REQUEST;
import static com.swyp.vs.vote.exception.VoteErrorCode.VOTE_SUBMISSION_UNAVAILABLE;

import com.swyp.vs.common.exception.ValidationError;
import com.swyp.vs.vote.controller.VoteController;
import java.util.List;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**투표 제출하는 api 에만 추가적으로 적용되는 예외**/
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = VoteController.class)
public class VoteSubmissionExceptionHandler {

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handleInvalidFields(MethodArgumentNotValidException exception) {
        List<ValidationError> errors = exception.getBindingResult().getFieldErrors().stream()
                .map(error -> new ValidationError(error.getField(), error.getDefaultMessage()))
                .toList();

        return problem(VOTE_INVALID_REQUEST, errors);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ProblemDetail handleUnreadableBody() {
        return problem(VOTE_INVALID_REQUEST, List.of());
    }

    @ExceptionHandler({
        TransientDataAccessException.class,
        DataAccessResourceFailureException.class,
        CannotCreateTransactionException.class
    })
    public ProblemDetail handleStorageUnavailable() {
        return problem(VOTE_SUBMISSION_UNAVAILABLE, List.of());
    }

    private static ProblemDetail problem(VoteErrorCode error, List<ValidationError> errors) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(error.status(), error.message());
        problem.setProperty("code", error.name());
        problem.setProperty("errors", errors);
        return problem;
    }
}
