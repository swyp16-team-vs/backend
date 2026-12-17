package com.swyp.vs.poll;

import java.util.Optional;

/** 신고가 사연 공개 상태를 바꾸는 통로. 호출하는 쪽의 쓰기 트랜잭션 안에서만 부른다. */
public interface PollModeration {

    /**
     * 사연 행을 잠그고 id와 공개 여부를 돌려준다. 없으면 빈 값이다.
     * 잠금은 호출한 트랜잭션이 끝날 때까지 유지되어 같은 사연의 신고를 순서대로 처리한다.
     */
    Optional<LockedPoll> lock(String slug);

    /** 공개 상태면 숨기고 true를 돌려준다. 이미 공개 상태가 아니면 false다. */
    boolean hide(long pollId);

    /** @param isPublic 공개 상태(PUBLIC)인지. 숨김, 삭제, 검수 대기는 false */
    record LockedPoll(long id, boolean isPublic) {}
}
