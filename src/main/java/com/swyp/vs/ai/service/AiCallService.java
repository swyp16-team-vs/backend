package com.swyp.vs.ai.service;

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
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** AI 이유 생성의 하루 상한과 호출 기록. 외부 호출은 트랜잭션 밖에서 한다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AiCallService {

    private static final int DAILY_LIMIT = 15;
    private static final int DAILY_FAILURE_LIMIT = 10;
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    private final AiCallRepository calls;
    private final MemberQuery members;
    private final Clock clock;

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
        long failed = count(memberId, today, List.of(AiCallStatus.FAILED));
        if (used >= DAILY_LIMIT || failed >= DAILY_FAILURE_LIMIT) {
            throw new BusinessException(AiErrorCode.AI_DAILY_LIMIT_EXCEEDED);
        }
        AiCall call = calls.save(AiCall.pendingReason(memberId, inputHash, now));
        return new ReasonCallSlot(call.getId(), (int) (DAILY_LIMIT - used - 1));
    }

    @Transactional
    public void succeed(long callId, String result) {
        calls.findById(callId).orElseThrow().succeed(result);
    }

    @Transactional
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
        return (int) Math.max(0, DAILY_LIMIT - used);
    }

    private static Instant startOfToday(Instant now) {
        return LocalDate.ofInstant(now, KST).atStartOfDay(KST).toInstant();
    }

    private long count(long memberId, Instant from, List<AiCallStatus> statuses) {
        return calls.countByMemberIdAndTypeAndStatusInAndRequestedAtGreaterThanEqual(
                memberId, AiCallType.REASON, statuses, from);
    }
}
