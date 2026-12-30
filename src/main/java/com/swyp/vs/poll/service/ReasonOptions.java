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
    private static final int REASONS_PER_SIDE = 3;
    private static final int MAX_REASONS = 6;

    private ReasonOptions() {}

    /**
     * 쪽별 최대 개수와 전체 개수를 확인한다. "기타"는 서버가 붙이므로 개수에 넣지 않는다.
     * 정도형은 A, B 구분이 생기기 전에 등록한 사연도 수정할 수 있게 COMMON을 함께 받는다.
     */
    static void validate(JudgeType judgeType, List<ReasonOptionInput> inputs) {
        long a = count(inputs, Side.A);
        long b = count(inputs, Side.B);
        long common = count(inputs, Side.COMMON);
        boolean valid = a <= REASONS_PER_SIDE
                && b <= REASONS_PER_SIDE
                && a + b + common <= MAX_REASONS
                && (judgeType == JudgeType.SCALE || common == 0);
        if (!valid) {
            throw new BusinessException(
                    CommonErrorCode.COMMON_VALIDATION_FAILED,
                    List.of(new ValidationError("reasonOptions", "판결 방식에 맞는 쪽과 개수로 보내 주세요.")));
        }
    }

    /** 쪽별로 순서를 1부터 매기고 "기타"를 맨 뒤에 붙인다. "기타"는 양자택일이면 A, B에 하나씩, 정도형이면 COMMON에 하나다. */
    static List<ReasonOption> build(Poll poll, JudgeType judgeType, List<ReasonOptionInput> inputs) {
        List<ReasonOption> options = new ArrayList<>();
        for (Side side : Side.values()) {
            int order = 0;
            for (ReasonOptionInput input : inputs) {
                if (input.side() == side) {
                    options.add(ReasonOption.create(poll, side, input.body(), input.edited(), ++order));
                }
            }
            if ((side == Side.COMMON) == (judgeType == JudgeType.SCALE)) {
                options.add(ReasonOption.create(poll, side, OTHER_REASON, false, ++order));
            }
        }
        return options;
    }

    private static long count(List<ReasonOptionInput> inputs, Side side) {
        return inputs.stream().filter(input -> input.side() == side).count();
    }
}
