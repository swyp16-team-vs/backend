package com.swyp.vs.vote.service;

/** 로그인 공유자의 링크로 유입 투표가 저장됐다. 커밋 뒤 공유 메신저 판정에 쓴다. */
record ShareInflowCounted(long sharerId) {}
