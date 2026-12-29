package com.swyp.vs.ai.service;

import com.swyp.vs.ai.TextCheckAiCalls;
import com.swyp.vs.ai.config.AiLimitProperties;
import com.swyp.vs.ai.domain.AiCall;
import com.swyp.vs.ai.domain.AiCallStatus;
import com.swyp.vs.ai.domain.AiCallType;
import com.swyp.vs.ai.exception.AiErrorCode;
import com.swyp.vs.ai.repository.AiCallRepository;
import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.member.MemberQuery;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** AI 이유 생성의 하루 상한과 호출 기록. 외부 호출은 트랜잭션 밖에서 한다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AiCallService implements TextCheckAiCalls {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    private final AiCallRepository calls;
    private final MemberQuery members;
    private final Clock clock;
    private final AiLimitProperties limits;

    /**
     * 회원 행을 잠그고 오늘(KST) 기록을 센 뒤 PENDING 기록을 남긴다.
     *
     * <p>REPEATABLE READ에서는 잠금 전에 일반 조회를 하면 집계가 그 시점의 스냅샷을 읽는다. 그래서 항상 새 트랜잭션에서 잠금을
     * 첫 조회로 둔다.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public ReasonCallSlot reserveReason(long memberId, byte[] inputHash) {
        if (!members.lockForSessionChange(memberId)) {
            throw new IllegalStateException("회원이 없습니다.");
        }
        Instant now = clock.instant();
        Instant today = startOfToday(now);
        long used = count(memberId, today, List.of(AiCallStatus.PENDING, AiCallStatus.READY));
        // 진행 중인 호출도 실패할 수 있으므로 실패 상한에는 PENDING을 함께 센다.
        long failureBudgetUsed = count(memberId, today, List.of(AiCallStatus.FAILED, AiCallStatus.PENDING));
        if (used >= limits.dailyLimit() || failureBudgetUsed >= limits.dailyFailureLimit()) {
            throw new BusinessException(AiErrorCode.AI_DAILY_LIMIT_EXCEEDED);
        }
        AiCall call = calls.save(AiCall.pendingReason(memberId, inputHash, now));
        return new ReasonCallSlot(call.getId(), (int) (limits.dailyLimit() - used - 1));
    }

    /** 이유 생성과 같은 방식으로 회원 행을 잠근 뒤 오늘(KST) 검사 기록을 센다. 상한을 넘으면 기록을 남기지 않는다. */
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public OptionalLong reserve(long memberId) {
        if (!members.lockForSessionChange(memberId)) {
            throw new IllegalStateException("회원이 없습니다.");
        }
        Instant now = clock.instant();
        // 실패한 호출도 실제로 나간 요청이므로 상한에 센다.
        long used = calls.countSince(
                memberId,
                AiCallType.TEXT_CHECK,
                List.of(AiCallStatus.PENDING, AiCallStatus.READY, AiCallStatus.FAILED),
                startOfToday(now));
        if (used >= limits.textCheckDailyLimit()) {
            return OptionalLong.empty();
        }
        return OptionalLong.of(
                calls.save(AiCall.pendingTextCheck(memberId, now)).getId());
    }

    // 부르는 쪽 트랜잭션의 스냅샷에는 reserve가 별도로 커밋한 호출이 보이지 않는다.
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void succeed(long callId) {
        calls.findById(callId).orElseThrow().succeed(null);
    }

    @Transactional
    public void succeed(long callId, String result) {
        calls.findById(callId).orElseThrow().succeed(result);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void fail(long callId) {
        calls.findById(callId).orElseThrow().fail();
    }

    /** 직전 전체 생성의 입력이 같으면 그 결과를 돌려준다. */
    public Optional<String> findReusableResult(long memberId, byte[] inputHash) {
        return calls.findFirstByMemberIdAndTypeAndStatusAndInputHashIsNotNullOrderByRequestedAtDescIdDesc(
                        memberId, AiCallType.REASON, AiCallStatus.READY)
                .filter(call -> Arrays.equals(call.getInputHash(), inputHash))
                .map(AiCall::getResult);
    }

    public int remainingToday(long memberId) {
        long used = count(memberId, startOfToday(clock.instant()), List.of(AiCallStatus.PENDING, AiCallStatus.READY));
        return (int) Math.max(0, limits.dailyLimit() - used);
    }

    private static Instant startOfToday(Instant now) {
        return LocalDate.ofInstant(now, KST).atStartOfDay(KST).toInstant();
    }

    private long count(long memberId, Instant from, List<AiCallStatus> statuses) {
        return calls.countSince(memberId, AiCallType.REASON, statuses, from);
    }
}
