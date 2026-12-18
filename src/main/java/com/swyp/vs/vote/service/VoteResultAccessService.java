package com.swyp.vs.vote.service;

import static com.swyp.vs.vote.exception.VoteErrorCode.VOTE_RESULT_NOT_AVAILABLE;

import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.poll.PollQuery;
import com.swyp.vs.poll.PollQuery.VotePoll;
import com.swyp.vs.vote.domain.Vote;
import com.swyp.vs.vote.repository.VoteRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class VoteResultAccessService {

    private final PollQuery pollQuery;
    private final VoteRepository voteRepository;
    private final Clock clock;

    /**
     * 권한 검사를 통과한 뒤 조회 서비스가 재사용하는 값이다.
     * 작성자와 마감 후 방문자는 투표 없이도 열람할 수 있어 myVote가 비어 있을 수 있다.
     */
    public record Access(VotePoll poll, Optional<Vote> myVote, Instant checkedAt) {}

    /**
     * 호출하는 조회 서비스의 읽기 트랜잭션 안에서 실행된다.
     * 결과 화면으로 직접 접근해도, 기타 의견 목록으로 직접 접근해도 같은 조건을 적용한다.
     */
    public Access getAccess(String slug, Long memberId, long deviceId) {

        VotePoll poll = pollQuery.getPublicPollForVoteResult(slug);
        var summary = poll.summary();

        // 마감 검사에 쓴 시각을 결과 응답에도 전달한다.
        Instant now = clock.instant();

        // 투표 여부로 권한을 판단하고, 결과 조회에서는 같은 투표로 myVote까지 복원한다.
        Optional<Vote> myVote = findMyVote(summary.id(), memberId, deviceId);

        // 로그인 계정과 작성 당시 기기 중 하나가 일치하면 작성자로 본다.
        boolean authorAccount = memberId != null && memberId.equals(summary.authorId());
        boolean authorDevice = Objects.equals(deviceId, summary.authorDeviceId());

        // 현재 시각이 expiresAt과 같은 순간부터 마감된 사연이다.
        boolean closed = !now.isBefore(summary.expiresAt());

        // 진행 중인 사연은 작성자 또는 실제 투표자만 열람할 수 있다.
        if (!closed && !authorAccount && !authorDevice && myVote.isEmpty()) {
            throw new BusinessException(VOTE_RESULT_NOT_AVAILABLE);
        }

        return new Access(poll, myVote, now);
    }

    /**
     * 로그인 계정과 현재 브라우저에 서로 다른 투표가 있으면 계정 투표를 우선한다.
     * 예를 들어 PC에서 로그인해 A에 투표하고 휴대폰에서 비회원으로 B에 투표했다면,
     * 휴대폰에서 같은 계정으로 로그인한 뒤에는 A가 내 투표다.
     */
    private Optional<Vote> findMyVote(long pollId, Long memberId, long deviceId) {
        if (memberId == null) {
            return voteRepository.findByPollIdAndDeviceIdAndMemberIdIsNull(pollId, deviceId);
        }

        // 계정 투표를 찾은 경우에는 기기 투표 조회 쿼리를 실행하지 않는다.
        return voteRepository
                .findByPollIdAndMemberId(pollId, memberId)
                .or(() -> voteRepository.findByPollIdAndDeviceIdAndMemberIdIsNull(pollId, deviceId));
    }
}
