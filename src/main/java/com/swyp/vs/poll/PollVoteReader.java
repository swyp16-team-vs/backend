package com.swyp.vs.poll;

import java.util.Collection;
import java.util.Map;
import java.util.Set;

/** 사연 조회에 필요한 투표 정보. vote 도메인이 구현한다 (poll이 vote를 참조하지 않기 위한 의존 역전). */
public interface PollVoteReader {

    /** 투표가 없는 사연은 결과에 없을 수 있다. */
    Map<Long, VoteTally> tally(Collection<Long> pollIds);

    Set<Long> findVotedPollIds(Viewer viewer);

    Set<Long> findPassedPollIds(Viewer viewer);
}
