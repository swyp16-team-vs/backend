package com.swyp.vs.poll;

import java.util.Optional;

/** 신고가 사연 공개 상태를 바꾸는 통로. 호출하는 쪽의 쓰기 트랜잭션 안에서만 부른다. */
public interface PollModeration {

    /**
     * 사연 행을 잠그고 공개 상태면 id를 돌려준다. 없거나 공개 상태가 아니면 빈 값이다.
     * 잠금은 호출한 트랜잭션이 끝날 때까지 유지되어 같은 사연의 신고를 순서대로 처리한다.
     */
    Optional<Long> lockPublic(String slug);

    /** 공개 상태면 숨기고 true를 돌려준다. 이미 공개 상태가 아니면 false다. */
    boolean hide(long pollId);
}
