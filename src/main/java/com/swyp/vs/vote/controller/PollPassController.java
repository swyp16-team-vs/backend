package com.swyp.vs.vote.controller;

import static com.swyp.vs.vote.exception.VoteErrorCode.*;

import com.swyp.vs.common.auth.*;
import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.vote.service.PollPassService;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
public class PollPassController {
    private final PollPassService passes;

    @PostMapping("/api/v1/polls/{slug}/passes")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void pass(
            @PathVariable String slug,
            @LoginUser(optional = true, requireOrigin = true) AuthenticatedMember member,
            @RequestAttribute(VisitorContext.ATTRIBUTE) VisitorContext visitor) {
        if (!visitor.hadValidCookie()) throw new BusinessException(VOTE_VOTER_KEY_REQUIRED);
        try {
            passes.pass(slug, member == null ? null : member.memberId(), visitor.deviceId());
        } catch (TransientDataAccessException
                | DataAccessResourceFailureException
                | CannotCreateTransactionException e) {
            throw new BusinessException(VOTE_PASS_UNAVAILABLE);
        }
    }
}
