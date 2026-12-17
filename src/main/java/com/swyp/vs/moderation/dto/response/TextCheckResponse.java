package com.swyp.vs.moderation.dto.response;

import com.swyp.vs.moderation.service.ModerationService.FieldResult;
import java.util.List;

public record TextCheckResponse(boolean passed, boolean privacyWarning, List<Result> results) {

    public static TextCheckResponse from(List<FieldResult> results) {
        return new TextCheckResponse(
                results.stream().noneMatch(FieldResult::profanityDetected),
                results.stream().anyMatch(FieldResult::privacyWarning),
                results.stream().map(Result::from).toList());
    }

    public record Result(String field, boolean profanityDetected, boolean privacyWarning) {

        static Result from(FieldResult result) {
            return new Result(result.field(), result.profanityDetected(), result.privacyWarning());
        }
    }
}
