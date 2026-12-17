package com.swyp.vs.report.repository;

import com.swyp.vs.report.domain.ReportReason;

public record ReasonCount(ReportReason reason, long count) {}
