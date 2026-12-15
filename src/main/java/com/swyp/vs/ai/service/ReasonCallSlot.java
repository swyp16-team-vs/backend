package com.swyp.vs.ai.service;

/** @param remainingToday 이번 호출이 성공했을 때 남는 횟수 */
public record ReasonCallSlot(long callId, int remainingToday) {}
