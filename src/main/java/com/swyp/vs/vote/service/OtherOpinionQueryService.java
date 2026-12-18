package com.swyp.vs.vote.service;

import com.swyp.vs.common.response.ApiResponse;
import com.swyp.vs.vote.dto.response.OtherOpinionListResponse;
import com.swyp.vs.vote.dto.response.OtherOpinionResponse;
import com.swyp.vs.vote.repository.OtherOpinionRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class OtherOpinionQueryService {

    private final VoteResultAccessService accessService;
    private final OtherOpinionRepository otherOpinionRepository;

    /** 결과 화면과 같은 열람 권한을 검사한 뒤 전체 목록과 그 크기를 함께 반환한다. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ApiResponse<OtherOpinionListResponse> getOpinions(String slug, Long memberId, long deviceId) {
        var access = accessService.getAccess(slug, memberId, deviceId);
        List<OtherOpinionResponse> opinions =
                otherOpinionRepository
                        .findAllPublicOpinions(access.poll().summary().id())
                        .stream()
                        .map(OtherOpinionResponse::from)
                        .toList();
        return ApiResponse.of(new OtherOpinionListResponse(opinions.size(), opinions));
    }
}
