package com.swyp.vs.poll.service;

/** 멈춘 것으로 보이는 PENDING 판결 */
record StalledVerdict(long pollId, int attempt) {}
