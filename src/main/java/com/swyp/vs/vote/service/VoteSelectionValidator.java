package com.swyp.vs.vote.service;

import static com.swyp.vs.vote.exception.VoteErrorCode.VOTE_INVALID_REQUEST;

import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.poll.PollQuery.ReasonOptionSummary;
import com.swyp.vs.vote.dto.request.SubmitVoteRequest;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;

@Component
public class VoteSelectionValidator {

    // 결정 값과 이유
    public record Selection(int decisionValue, List<ReasonOptionSummary> selectedReasons) {}

    // 사연 유형(binary, scale)에 맞게 투표값과 선택 이유 검증하기
    public Selection validate(String judgeType, SubmitVoteRequest request, List<ReasonOptionSummary> pollReasons) {
        int decisionValue;
        Set<String> allowedReasonSides;

        switch (judgeType) {
            case "BINARY" -> {
                if (request.score() != null || !("A".equals(request.side()) || "B".equals(request.side()))) {
                    throw new BusinessException(VOTE_INVALID_REQUEST);
                }

                decisionValue = "A".equals(request.side()) ? 10 : 0;
                allowedReasonSides = Set.of(request.side());
            }
            case "SCALE" -> {
                Integer score = request.score();
                if (request.side() != null || score == null || score < 0 || score > 10) {
                    throw new BusinessException(VOTE_INVALID_REQUEST);
                }

                decisionValue = score;
                // 정도형은 점수가 어느 쪽이든 양쪽 이유를 모두 고를 수 있다.
                allowedReasonSides = Set.of("A", "B", "COMMON");
            }
            default -> throw new IllegalStateException("지원하지 않는 사연 유형: " + judgeType);
        }

        Set<String> requestedIds = new HashSet<>(request.reasonPublicIds());
        if (requestedIds.size() != request.reasonPublicIds().size()) {
            throw new BusinessException(VOTE_INVALID_REQUEST);
        }

        List<ReasonOptionSummary> selectedReasons = pollReasons.stream()
                .filter(reason -> requestedIds.contains(reason.publicId()))
                .filter(reason -> allowedReasonSides.contains(reason.side()))
                .toList();

        if (selectedReasons.size() != requestedIds.size()) {
            throw new BusinessException(VOTE_INVALID_REQUEST);
        }

        // 기타 선택과 기타 의견 일치 검증: 기타를 골랐으면 의견이 있어야 하고, 안 골랐으면 없어야 한다. 길이(10자 이상)는 요청 검증이 맡는다.
        boolean otherSelected = selectedReasons.stream().anyMatch(ReasonOptionSummary::isOther);
        if (otherSelected != (request.otherOpinion() != null)) {
            throw new BusinessException(VOTE_INVALID_REQUEST);
        }

        return new Selection(decisionValue, selectedReasons);
    }
}
