package com.swyp.vs.poll.service;

import com.swyp.vs.poll.PollVoteReader;
import com.swyp.vs.poll.Viewer;
import com.swyp.vs.poll.VoteTally;
import java.util.Collection;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/** 임시 구현. vote 도메인이 PollVoteReader를 구현하면 삭제한다. */
@Component
class EmptyPollVoteReader implements PollVoteReader {

    @Override
    public Map<Long, VoteTally> tally(Collection<Long> pollIds) {
        return Map.of();
    }

    @Override
    public Set<Long> findVotedPollIds(Viewer viewer) {
        return Set.of();
    }

    @Override
    public Set<Long> findPassedPollIds(Viewer viewer) {
        return Set.of();
    }
}
