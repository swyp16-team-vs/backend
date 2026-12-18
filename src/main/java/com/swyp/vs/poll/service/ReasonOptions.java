package com.swyp.vs.poll.service;

import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.common.exception.CommonErrorCode;
import com.swyp.vs.common.exception.ValidationError;
import com.swyp.vs.poll.domain.JudgeType;
import com.swyp.vs.poll.domain.Poll;
import com.swyp.vs.poll.domain.ReasonOption;
import com.swyp.vs.poll.domain.Side;
import com.swyp.vs.poll.dto.request.CreatePollRequest.ReasonOptionInput;
import java.util.ArrayList;
import java.util.List;

/** 등록과 수정이 함께 쓰는 이유 선택지 규칙. "기타"는 서버가 붙인다. */
final class ReasonOptions {

    static final String OTHER_REASON = ReasonOption.OTHER_BODY;
    private static final int BINARY_REASONS_PER_SIDE = 3;
    private static final int SCALE_REASONS = 6;

    private ReasonOptions() {}

    /** 쪽별 최대 개수와 쪽 조합을 확인한다. "기타"는 서버가 붙이므로 개수에 넣지 않는다. */
    static void validate(JudgeType judgeType, List<ReasonOptionInput> inputs) {
        long a = count(inputs, Side.A);
        long b = count(inputs, Side.B);
        long common = count(inputs, Side.COMMON);
        boolean valid = judgeType == JudgeType.BINARY
                ? common == 0 && a <= BINARY_REASONS_PER_SIDE && b <= BINARY_REASONS_PER_SIDE
                : a == 0 && b == 0 && common <= SCALE_REASONS;
        if (!valid) {
            throw new BusinessException(
                    CommonErrorCode.COMMON_VALIDATION_FAILED,
                    List.of(new ValidationError("reasonOptions", "판결 방식에 맞는 쪽과 개수로 보내 주세요.")));
        }
    }

    /** 받은 항목에 "기타"를 쪽마다(정도형은 한 번) 맨 뒤에 붙인다. 쪽별 순서는 1부터다. */
    static List<ReasonOption> build(Poll poll, JudgeType judgeType, List<ReasonOptionInput> inputs) {
        List<Side> sides = judgeType == JudgeType.BINARY ? List.of(Side.A, Side.B) : List.of(Side.COMMON);
        List<ReasonOption> options = new ArrayList<>();
        for (Side side : sides) {
            int order = 0;
            for (ReasonOptionInput input : inputs) {
                if (input.side() == side) {
                    options.add(ReasonOption.create(poll, side, input.body(), input.edited(), ++order));
                }
            }
            options.add(ReasonOption.create(poll, side, OTHER_REASON, false, ++order));
        }
        return options;
    }

    private static long count(List<ReasonOptionInput> inputs, Side side) {
        return inputs.stream().filter(input -> input.side() == side).count();
    }
}
