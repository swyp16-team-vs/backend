package com.swyp.vs.poll.service;

import static com.swyp.vs.poll.exception.PollErrorCode.*;

import com.swyp.vs.activity.ServerEventLog;
import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.poll.domain.Poll;
import com.swyp.vs.poll.repository.PollRepository;
import com.swyp.vs.reward.PointRewarder;
import java.time.Clock;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 글쓴이가 내 사연을 소프트 삭제하고 등록 포인트를 회수한다. 투표와 이유 선택지는 파기 배치까지 보존한다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PollDeleteService {

    private final PollRepository polls;
    private final ServerEventLog serverEvents;
    private final PointRewarder rewards;
    private final Clock clock;

    /** 이미 삭제된 사연이면 아무것도 하지 않는다. 그래서 회수도 사연당 한 번만 일어난다. */
    @Transactional
    public void delete(long memberId, String slug) {
        // 수정, AI 판결 재시도와 같은 사연 행 잠금으로 순서를 맞춘다. 잠그지 않으면 늦게 끝난 수정이 삭제 상태를 덮어쓸 수 있다.
        // 회원 행은 잠그지 않는다. 수정이 사연을 잠근 채 별도 연결에서 회원을 잠그므로, 회원을 먼저 잡으면 감지되지 않는 교착이 생긴다.
        // 회수 행 INSERT의 FK 검사가 회원 행에 S 잠금만 건다. 회수는 음수라 레벨 UPDATE(X)로 이어지지 않는다.
        Poll poll = polls.findBySlugForUpdate(slug).orElseThrow(() -> new BusinessException(POLL_NOT_FOUND));
        if (!Long.valueOf(memberId).equals(poll.getAuthorId())) {
            throw new BusinessException(POLL_NOT_AUTHOR);
        }
        Instant now = clock.instant();
        if (!poll.delete(now)) {
            return;
        }
        long eventId = serverEvents.recordPollDeleted(memberId, poll.getId(), now);
        rewards.revokePollRegistration(memberId, poll.getId(), eventId, now);
    }
}
