package com.swyp.vs.poll;

import java.util.Collection;
import java.util.Map;
import java.util.Set;

/** 사연 조회에 필요한 투표 정보. vote 도메인이 구현한다 (poll이 vote를 참조하지 않기 위한 의존 역전). */
public interface PollVoteReader {

    /** 투표가 없는 사연은 결과에 없을 수 있다. */
    // tally가 가져오는 값: id, a편 사람수, b편 사람수 -> 백분율 -> 카드 응답으로 감.
    Map<Long, VoteTally> tally(Collection<Long> pollIds);

    // 단일 사연의 득표수만 세는 메서드 -> 사연 상세 get
    long countVotes(long pollId);

    Set<Long> findVotedPollIds(Viewer viewer);

    Set<Long> findPassedPollIds(Viewer viewer);
}
