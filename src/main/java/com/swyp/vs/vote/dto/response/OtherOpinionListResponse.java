package com.swyp.vs.vote.dto.response;

import java.util.List;

public record OtherOpinionListResponse(
        // 해당 사연의 공개 기타 의견 전체 개수
        long totalCount, List<OtherOpinionResponse> otherOpinions) {}
