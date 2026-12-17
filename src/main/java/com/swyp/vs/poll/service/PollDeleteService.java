package com.swyp.vs.poll.service;

import static com.swyp.vs.poll.exception.PollErrorCode.*;

import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.poll.domain.Poll;
import com.swyp.vs.poll.repository.PollRepository;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 글쓴이가 내 사연을 소프트 삭제한다. 투표와 이유 선택지는 파기 배치까지 보존한다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PollDeleteService {

    private final PollRepository polls;
    private final Clock clock;

    /** 이미 삭제된 사연이면 아무것도 하지 않는다. 등록 포인트 회수는 포인트 도메인이 생기면 붙인다. */
    @Transactional
    public void delete(long memberId, String slug) {
        // 수정, AI 판결 재시도와 같은 사연 행 잠금으로 순서를 맞춘다. 잠그지 않으면 늦게 끝난 수정이 삭제 상태를 덮어쓸 수 있다.
        Poll poll = polls.findBySlugForUpdate(slug).orElseThrow(() -> new BusinessException(POLL_NOT_FOUND));
        if (!Long.valueOf(memberId).equals(poll.getAuthorId())) {
            throw new BusinessException(POLL_NOT_AUTHOR);
        }
        poll.delete(clock.instant());
    }
}
