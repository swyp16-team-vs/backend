package com.swyp.vs.vote.controller;

import static com.swyp.vs.vote.exception.VoteErrorCode.VOTE_OTHER_OPINIONS_UNAVAILABLE;
import static com.swyp.vs.vote.exception.VoteErrorCode.VOTE_RESULT_UNAVAILABLE;

import com.swyp.vs.common.auth.AuthenticatedMember;
import com.swyp.vs.common.auth.LoginUser;
import com.swyp.vs.common.auth.VisitorContext;
import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.common.response.ApiResponse;
import com.swyp.vs.vote.dto.response.OtherOpinionListResponse;
import com.swyp.vs.vote.dto.response.VoteResultResponse;
import com.swyp.vs.vote.service.OtherOpinionQueryService;
import com.swyp.vs.vote.service.VoteResultQueryService;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class VoteResultController {

    private final OtherOpinionQueryService otherOpinionQueryService;
    private final VoteResultQueryService voteResultQueryService;

    // 판결 결과 조회
    @GetMapping("/api/v1/polls/{slug}/result")
    public ResponseEntity<ApiResponse<VoteResultResponse>> getResult(
            @PathVariable("slug") String slug,
            @LoginUser(optional = true) AuthenticatedMember member,
            @RequestAttribute(VisitorContext.ATTRIBUTE) VisitorContext visitor) {

        Long memberId = member == null ? null : member.memberId();

        try {
            VoteResultResponse result = voteResultQueryService.getResult(slug, memberId, visitor.deviceId());

            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.of(result));
        } catch (TransientDataAccessException
                | DataAccessResourceFailureException
                | CannotCreateTransactionException e) {
            throw new BusinessException(VOTE_RESULT_UNAVAILABLE);
        }
    }

    /** 모두 보기 화면에 공개 의견 전체를 반환한다. */
    @GetMapping("/api/v1/polls/{slug}/result/other-opinions")
    public ResponseEntity<ApiResponse<OtherOpinionListResponse>> getOpinions(
            @PathVariable("slug") String slug,
            @LoginUser(optional = true) AuthenticatedMember member,
            @RequestAttribute(VisitorContext.ATTRIBUTE) VisitorContext visitor) {
        Long memberId = member == null ? null : member.memberId();
        try {
            var response = otherOpinionQueryService.getOpinions(slug, memberId, visitor.deviceId());
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(response);
        } catch (TransientDataAccessException
                | DataAccessResourceFailureException
                | CannotCreateTransactionException e) {
            throw new BusinessException(VOTE_OTHER_OPINIONS_UNAVAILABLE);
        }
    }
}
