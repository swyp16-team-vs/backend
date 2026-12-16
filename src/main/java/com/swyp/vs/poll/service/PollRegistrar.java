package com.swyp.vs.poll.service;

import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.common.exception.CommonErrorCode;
import com.swyp.vs.common.exception.ValidationError;
import com.swyp.vs.member.MemberQuery;
import com.swyp.vs.moderation.ModerationQuery;
import com.swyp.vs.moderation.ModerationQuery.ReviewReason;
import com.swyp.vs.poll.domain.AiVerdict;
import com.swyp.vs.poll.domain.AiVerdictRequested;
import com.swyp.vs.poll.domain.JudgeType;
import com.swyp.vs.poll.domain.Poll;
import com.swyp.vs.poll.domain.ReasonOption;
import com.swyp.vs.poll.domain.Side;
import com.swyp.vs.poll.dto.request.CreatePollRequest;
import com.swyp.vs.poll.dto.request.CreatePollRequest.ReasonOptionInput;
import com.swyp.vs.poll.exception.PollErrorCode;
import com.swyp.vs.poll.repository.AiVerdictRepository;
import com.swyp.vs.poll.repository.PollRepository;
import com.swyp.vs.poll.repository.ReasonOptionRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 사연 등록의 쓰기 트랜잭션. 외부 AI 호출은 여기에 넣지 않는다. 회원 행 잠금을 잡은 채 기다리면 같은 회원의 다른 요청이 모두 멈추기 때문이다.
 *
 * <p>하루 상한은 회원 행 잠금 아래에서 확인한다. 잠금이 첫 조회라 이후 일반 조회도 잠금을 얻은 뒤 시점의 값을 읽는다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PollRegistrar {

    static final int DAILY_POLL_LIMIT = 5;
    static final String OTHER_REASON = "기타: 자유로운 의견";
    private static final int BINARY_REASONS_PER_SIDE = 3;
    private static final int SCALE_REASONS = 6;
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    private final PollRepository polls;
    private final ReasonOptionRepository reasons;
    private final AiVerdictRepository verdicts;
    private final MemberQuery members;
    private final ModerationQuery moderation;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    /**
     * 잠금 없이 하는 사전 확인. 이미 상한이면 AI 검사를 하기 전에 거절한다. 동시 요청을 막는 것은 {@link #register}의 잠금 아래 확인이다.
     */
    public void checkDailyLimit(long memberId) {
        requireUnderDailyLimit(memberId, clock.instant());
    }

    private void requireUnderDailyLimit(long memberId, Instant now) {
        Instant startOfToday = LocalDate.ofInstant(now, KST).atStartOfDay(KST).toInstant();
        if (polls.countByAuthorIdAndCreatedAtGreaterThanEqual(memberId, startOfToday) >= DAILY_POLL_LIMIT) {
            throw new BusinessException(PollErrorCode.POLL_DAILY_LIMIT_EXCEEDED);
        }
    }

    @Transactional
    public Poll register(long memberId, long deviceId, CreatePollRequest request, ReviewReason reviewReason) {
        if (!members.lockForSessionChange(memberId)) {
            throw new IllegalStateException("회원이 없습니다.");
        }

        Instant now = clock.instant();
        requireUnderDailyLimit(memberId, now);

        Poll poll = polls.save(Poll.create(
                memberId,
                deviceId,
                request.title(),
                request.category(),
                request.judgeType(),
                request.optionA(),
                request.optionB(),
                request.body(),
                request.duration(),
                now));
        reasons.saveAll(reasonOptions(poll, request));
        verdicts.save(AiVerdict.pending(poll, now));
        if (reviewReason != null) {
            moderation.queueForReview(poll.getId(), poll.getSlug(), reviewReason);
        }
        // 커밋 뒤에 AI 판결 생성이 시작된다.
        events.publishEvent(new AiVerdictRequested(poll.getId()));
        return poll;
    }

    /** 받은 항목에 "기타"를 쪽마다(정도형은 한 번) 맨 뒤에 붙인다. 쪽별 순서는 1부터다. */
    private static List<ReasonOption> reasonOptions(Poll poll, CreatePollRequest request) {
        List<Side> sides = request.judgeType() == JudgeType.BINARY ? List.of(Side.A, Side.B) : List.of(Side.COMMON);
        List<ReasonOption> options = new ArrayList<>();
        for (Side side : sides) {
            int order = 0;
            for (ReasonOptionInput input : request.reasonOptions()) {
                if (input.side() == side) {
                    options.add(ReasonOption.create(poll, side, input.body(), input.edited(), ++order));
                }
            }
            options.add(ReasonOption.create(poll, side, OTHER_REASON, false, ++order));
        }
        return options;
    }

    /** 쪽별 최대 개수와 쪽 조합을 확인한다. "기타"는 서버가 붙이므로 개수에 넣지 않는다. */
    static void validateReasons(CreatePollRequest request) {
        boolean binary = request.judgeType() == JudgeType.BINARY;
        long a = request.reasonOptions().stream()
                .filter(input -> input.side() == Side.A)
                .count();
        long b = request.reasonOptions().stream()
                .filter(input -> input.side() == Side.B)
                .count();
        long common = request.reasonOptions().stream()
                .filter(input -> input.side() == Side.COMMON)
                .count();
        boolean valid = binary
                ? common == 0 && a <= BINARY_REASONS_PER_SIDE && b <= BINARY_REASONS_PER_SIDE
                : a == 0 && b == 0 && common <= SCALE_REASONS;
        if (!valid) {
            throw new BusinessException(
                    CommonErrorCode.COMMON_VALIDATION_FAILED,
                    List.of(new ValidationError("reasonOptions", "판결 방식에 맞는 쪽과 개수로 보내 주세요.")));
        }
    }
}
