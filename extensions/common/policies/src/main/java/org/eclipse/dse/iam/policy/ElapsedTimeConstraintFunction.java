package org.eclipse.dse.iam.policy;

import org.eclipse.edc.policy.engine.spi.DynamicAtomicConstraintRuleFunction;
import org.eclipse.edc.policy.model.Duty;
import org.eclipse.edc.policy.model.Operator;
import org.eclipse.edc.policy.model.Rule;
import org.eclipse.edc.spi.result.Result;

import java.util.EnumSet;
import java.util.OptionalInt;
import java.util.Set;
import javax.xml.datatype.DatatypeFactory;

import static org.eclipse.dse.iam.policy.PolicyConstants.DELETE_ACTION;
import static org.eclipse.dse.iam.policy.PolicyConstants.ELAPSED_TIME_CONSTRAINT;

/**
 * Declared, not evaluated: validates {@code odrl:elapsedTime} so that the policy can be stored and carried, but never
 * enforces it. Allowed only on a Duty whose action is {@code odrl:delete} (registered on {@code Duty}; the action is
 * checked here), with operator {@code odrl:lt} or {@code odrl:lteq} and a plain-string xsd:duration of at most
 * {@value #MAX_LENGTH} characters, non-negative; zero is accepted with {@code lteq} only ({@code lt} zero is
 * unsatisfiable). No maximum duration. It is only registered for {@link DeclaredTermsPolicyContext}, which nothing
 * evaluates; {@link #evaluate} reports a problem and denies, so a wiring mistake cannot turn the term into a silent
 * permit (#1087).
 */
public class ElapsedTimeConstraintFunction<R extends Rule> implements DynamicAtomicConstraintRuleFunction<R, DeclaredTermsPolicyContext> {

    static final int MAX_LENGTH = 64;

    private static final Set<Operator> OPERATORS = EnumSet.of(Operator.LT, Operator.LEQ);

    @Override
    public boolean canHandle(Object leftValue) {
        return leftValue instanceof String left && ELAPSED_TIME_CONSTRAINT.equals(left);
    }

    @Override
    public Result<Void> validate(Object leftValue, Operator operator, Object rightValue, R rule) {
        if (!OPERATORS.contains(operator)) {
            return Result.failure("Declared term '%s' requires operator LT or LEQ (odrl:lt, odrl:lteq), but was %s".formatted(leftValue, operator));
        }
        if (!(rule instanceof Duty duty) || duty.getAction() == null || !DELETE_ACTION.equals(duty.getAction().getType())) {
            return Result.failure("Declared term '%s' is only allowed on a duty whose action is odrl:delete".formatted(leftValue));
        }
        if (!(rightValue instanceof String right) || right.length() > MAX_LENGTH) {
            return Result.failure("Declared term '%s' requires an xsd:duration right operand of at most %d characters (e.g. PT24H, P30D), but was '%s'".formatted(leftValue, MAX_LENGTH, rightValue));
        }
        if (right.startsWith("-")) {
            return Result.failure("Declared term '%s' requires a non-negative xsd:duration right operand (e.g. PT24H, P30D), but was '%s'".formatted(leftValue, rightValue));
        }
        var sign = durationSign(right);
        if (sign.isEmpty() || sign.getAsInt() < 0) {
            return Result.failure("Declared term '%s' requires a non-negative xsd:duration right operand (e.g. PT24H, P30D), but was '%s'".formatted(leftValue, rightValue));
        }
        if (operator == Operator.LT && sign.getAsInt() == 0) {
            return Result.failure("Declared term '%s' with operator odrl:lt requires a positive duration, but was '%s' (use odrl:lteq for zero)".formatted(leftValue, rightValue));
        }
        return Result.success();
    }

    @Override
    public boolean evaluate(Object leftValue, Operator operator, Object rightValue, R rule, DeclaredTermsPolicyContext context) {
        context.reportProblem("Declared term '%s' is not evaluated (scope %s, see #1087)".formatted(leftValue, DeclaredTermsPolicyContext.DECLARED_SCOPE));
        return false;
    }

    private static OptionalInt durationSign(String value) {
        if (value.isEmpty()) {
            return OptionalInt.empty();
        }
        try {
            // per call: DatatypeFactory is not documented as thread-safe
            return OptionalInt.of(DatatypeFactory.newDefaultInstance().newDuration(value).getSign());
        } catch (IllegalArgumentException | UnsupportedOperationException e) {
            return OptionalInt.empty();
        }
    }
}
