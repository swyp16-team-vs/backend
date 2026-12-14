package com.swyp.vs.poll.dto.response;

import com.swyp.vs.poll.domain.Category;
import java.util.Map;

/** categoryCounts는 첫 페이지에서만 채운다. */
public record PollListMeta(String nextCursor, boolean hasNext, long totalCount, Map<Category, Long> categoryCounts) {}
