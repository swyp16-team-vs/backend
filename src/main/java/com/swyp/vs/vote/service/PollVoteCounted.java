package com.swyp.vs.vote.service;

/** 글쓴이가 있는 사연에 투표가 저장됐다. 커밋 뒤 인기 사연가 판정에 쓴다. */
record PollVoteCounted(long authorId, long totalVotes) {}
