package com.swyp.vs.ai.dto.request;

import com.swyp.vs.ai.domain.ReasonScope;
import com.swyp.vs.ai.domain.Side;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/** scope가 ITEM일 때 title이 있는지, side와 existingReasonOptions가 판결 방식과 맞는지 확인한다. */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = ValidReasonScope.Validator.class)
public @interface ValidReasonScope {

    String message() default "판결 방식에 맞지 않습니다.";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ValidReasonScope, ReasonSuggestionRequest> {

        private static final int PER_SIDE = 3;
        /** 전체 6개에서 다시 만들 항목을 뺀 개수 */
        private static final int MAX_EXISTING = 5;

        @Override
        public boolean isValid(ReasonSuggestionRequest request, ConstraintValidatorContext context) {
            if (request.judgeType() == null || request.scope() != ReasonScope.ITEM) {
                return true;
            }
            if (request.title() == null) {
                return reject(context, "title");
            }
            if (request.side() == null || !request.side().matches(request.judgeType())) {
                return reject(context, "side");
            }
            var existing = request.existingReasonOptions();
            if (existing.stream()
                    .anyMatch(option -> option == null
                            || (option.side() != null && !option.side().matches(request.judgeType())))) {
                return reject(context, "existingReasonOptions");
            }
            Map<Side, Long> counts = existing.stream()
                    .map(ReasonSuggestionRequest.ExistingReason::side)
                    .filter(Objects::nonNull)
                    .collect(Collectors.groupingBy(side -> side, Collectors.counting()));
            boolean tooMany = existing.size() > MAX_EXISTING
                    || counts.entrySet().stream().anyMatch(entry -> {
                        if (entry.getKey() == Side.COMMON) {
                            return false;
                        }
                        // 다시 만들 항목이 빠지므로 같은 쪽은 2개까지다.
                        int max = entry.getKey() == request.side() ? PER_SIDE - 1 : PER_SIDE;
                        return entry.getValue() > max;
                    });
            return !tooMany || reject(context, "existingReasonOptions");
        }

        private static boolean reject(ConstraintValidatorContext context, String field) {
            context.disableDefaultConstraintViolation();
            context.buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
                    .addPropertyNode(field)
                    .addConstraintViolation();
            return false;
        }
    }
}
