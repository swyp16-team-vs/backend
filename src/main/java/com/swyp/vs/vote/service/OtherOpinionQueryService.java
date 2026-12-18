package com.swyp.vs.vote.service;

import static com.swyp.vs.vote.exception.VoteErrorCode.VOTE_OTHER_OPINIONS_INVALID_QUERY;

import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.common.response.ApiResponse;
import com.swyp.vs.vote.dto.response.OtherOpinionListMeta;
import com.swyp.vs.vote.dto.response.OtherOpinionListResponse;
import com.swyp.vs.vote.dto.response.OtherOpinionResponse;
import com.swyp.vs.vote.repository.OtherOpinionRepository;
import com.swyp.vs.vote.repository.OtherOpinionRepository.OpinionPreview;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class OtherOpinionQueryService {

    private static final int PAGE_SIZE = 20; //limit

    private final VoteResultAccessService accessService;
    private final OtherOpinionRepository otherOpinionRepository;

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ApiResponse<OtherOpinionListResponse> getOpinions(
        String slug, Long memberId, long deviceId, String cursor) {

        //열람 권한 확인
        var access = accessService.getAccess(slug, memberId, deviceId);
        long pollId = access.poll().summary().id();

        //최대 21개 읽기. 앞 20개만 response에 담는다.
        List<OpinionPreview> rows = findPage(pollId, cursor);
        List<OtherOpinionResponse> opinions = rows.stream()
            .limit(PAGE_SIZE)
            .map(OtherOpinionResponse::from)
            .toList();

        String nextCursor = rows.size() > PAGE_SIZE
            ? opinions.get(PAGE_SIZE - 1).publicId()
            : null;

        //전체 개수와 커서를 담아서 반환
        long totalCount = otherOpinionRepository.countPublicOpinions(pollId);
        return ApiResponse.of(
            new OtherOpinionListResponse(totalCount, opinions),
            new OtherOpinionListMeta(nextCursor));
    }

    private List<OpinionPreview> findPage(long pollId, String cursor) {
        int fetchSize = PAGE_SIZE + 1;

        if (cursor == null) { //첫요청
            return otherOpinionRepository.findFirstPublicOpinions(pollId, fetchSize);
        }
        if (cursor.isBlank()) { //?cursor= 에서 끝난 경우, 값이 빈 경우
            throw new BusinessException(VOTE_OTHER_OPINIONS_INVALID_QUERY);
        }

        var position = otherOpinionRepository.findCursorPosition(pollId, cursor)
            .orElseThrow(() -> new BusinessException(VOTE_OTHER_OPINIONS_INVALID_QUERY));

        return otherOpinionRepository.findPublicOpinionsAfter(
            pollId, position.getCreatedAt(), position.getVoteId(), fetchSize);
    }
}
