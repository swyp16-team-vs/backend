package com.swyp.vs.common.exception;

public record ValidationError(String field, String message) {}
