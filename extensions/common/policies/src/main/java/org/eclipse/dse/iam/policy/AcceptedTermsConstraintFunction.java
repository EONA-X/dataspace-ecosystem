package org.eclipse.dse.iam.policy;

import org.eclipse.edc.policy.engine.spi.DynamicAtomicConstraintRuleFunction;
import org.eclipse.edc.policy.model.Operator;
import org.eclipse.edc.policy.model.Rule;
import org.eclipse.edc.spi.result.Result;

import java.net.URI;
import java.net.URISyntaxException;

import static org.eclipse.dse.iam.policy.PolicyConstants.ACCEPTED_TERMS_CONSTRAINT;
import static org.eclipse.dse.iam.policy.PolicyConstants.termIris;

/**
 * Declared, not evaluated: validates {@code eox-policy:acceptedTerms} (an {@code odrl:eq} against an absolute http(s) IRI with an authority, or a urn) so
 * that the policy can be stored and carried, but never enforces it. It is only registered for
 * {@link DeclaredTermsPolicyContext}, which nothing evaluates; {@link #evaluate} reports a problem and denies, so a
 * wiring mistake cannot turn the term into a silent permit.
 */
public class AcceptedTermsConstraintFunction<R extends Rule> implements DynamicAtomicConstraintRuleFunction<R, DeclaredTermsPolicyContext> {

    @Override
    public boolean canHandle(Object leftValue) {
        return leftValue instanceof String left && termIris(ACCEPTED_TERMS_CONSTRAINT).contains(left);
    }

    @Override
    public Result<Void> validate(Object leftValue, Operator operator, Object rightValue, R rule) {
        if (operator != Operator.EQ) {
            return Result.failure("Declared term '%s' requires operator EQ (odrl:eq), but was %s".formatted(leftValue, operator));
        }
        if (!(rightValue instanceof String right) || !isAbsoluteIri(right)) {
            return Result.failure("Declared term '%s' requires an absolute IRI right operand, but was '%s'".formatted(leftValue, rightValue));
        }
        return Result.success();
    }

    @Override
    public boolean evaluate(Object leftValue, Operator operator, Object rightValue, R rule, DeclaredTermsPolicyContext context) {
        context.reportProblem("Declared term '%s' is not evaluated (scope %s, see #1009)".formatted(leftValue, DeclaredTermsPolicyContext.DECLARED_SCOPE));
        return false;
    }

    private static boolean isAbsoluteIri(String value) {
        try {
            var uri = new URI(value);
            // http(s) with an authority, or urn: rejects compact IRIs such as "eox-policy:terms", which identify nothing,
            // and other schemes (javascript://, ftp://, file://, data://); same rule as the Eona-X ODRL profile shapes v0.0.4
            var scheme = uri.getScheme();
            if (scheme == null) {
                return false;
            }
            var web = "http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme);
            return "urn".equalsIgnoreCase(scheme) || (web && uri.getAuthority() != null);
        } catch (URISyntaxException e) {
            return false;
        }
    }
}
