package org.eclipse.dse.iam.policy;

import jakarta.json.JsonArray;
import jakarta.json.JsonObject;
import jakarta.json.JsonString;
import jakarta.json.JsonValue;
import org.eclipse.edc.validator.spi.ValidationResult;
import org.eclipse.edc.validator.spi.Validator;
import org.eclipse.edc.validator.spi.Violation;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.stream.Stream;

import static org.eclipse.dse.iam.policy.PolicyConstants.DELETE_ACTION;
import static org.eclipse.dse.iam.policy.PolicyConstants.ELAPSED_TIME_CONSTRAINT;
import static org.eclipse.edc.jsonld.spi.PropertyAndTypeNames.ODRL_ACTION_ATTRIBUTE;
import static org.eclipse.edc.jsonld.spi.PropertyAndTypeNames.ODRL_ACTION_TYPE_ATTRIBUTE;
import static org.eclipse.edc.jsonld.spi.PropertyAndTypeNames.ODRL_CONSEQUENCE_ATTRIBUTE;
import static org.eclipse.edc.jsonld.spi.PropertyAndTypeNames.ODRL_CONSTRAINT_ATTRIBUTE;
import static org.eclipse.edc.jsonld.spi.PropertyAndTypeNames.ODRL_DUTY_ATTRIBUTE;
import static org.eclipse.edc.jsonld.spi.PropertyAndTypeNames.ODRL_LEFT_OPERAND_ATTRIBUTE;
import static org.eclipse.edc.jsonld.spi.PropertyAndTypeNames.ODRL_OBLIGATION_ATTRIBUTE;
import static org.eclipse.edc.jsonld.spi.PropertyAndTypeNames.ODRL_PERMISSION_ATTRIBUTE;
import static org.eclipse.edc.jsonld.spi.PropertyAndTypeNames.ODRL_PROHIBITION_ATTRIBUTE;
import static org.eclipse.edc.jsonld.spi.PropertyAndTypeNames.ODRL_REFINEMENT_ATTRIBUTE;
import static org.eclipse.edc.jsonld.spi.PropertyAndTypeNames.ODRL_REMEDY_ATTRIBUTE;
import static org.eclipse.edc.spi.constants.CoreConstants.EDC_NAMESPACE;
import static org.eclipse.edc.validator.spi.Violation.violation;

/**
 * #1087: only the positions the issue specifies are accepted, checked on the expanded JSON-LD of a policy definition.
 * <ul>
 *   <li>{@code odrl:delete} only as the action of a permission duty ({@code odrl:duty}) or a policy-level
 *   {@code odrl:obligation}; rejected on a Permission, a Prohibition, a consequence or a remedy;</li>
 *   <li>{@code odrl:elapsedTime} only as a direct {@code odrl:constraint} of such a delete duty or obligation;
 *   rejected everywhere else, including consequences, remedies, action refinements and logical constraints (EDC's
 *   own PolicyValidator never visits those).</li>
 * </ul>
 * EDC binds terms per IRI, whatever the rule kind, so this cannot be done by bindings. Registered next to EDC's own
 * {@code PolicyDefinitionValidator} (the registry composes validators). Engine-level validation is unchanged, see #1065.
 */
public class DeclaredTermsPlacementValidator implements Validator<JsonObject> {

    public static final String POLICY_DEFINITION_TYPE = EDC_NAMESPACE + "PolicyDefinition";

    private static final String POLICY = EDC_NAMESPACE + "policy";
    private static final String COMPACT_DELETE = "odrl:delete";
    private static final String COMPACT_ELAPSED_TIME = "odrl:elapsedTime";
    private static final String DELETE_MESSAGE = "Action odrl:delete is only allowed on a Duty of a Permission or on an obligation, but was used on a %s";
    private static final String ELAPSED_TIME_MESSAGE = "Left operand odrl:elapsedTime is only allowed as a direct constraint of an odrl:delete duty or obligation (odrl:duty of a permission, or odrl:obligation)";

    @Override
    public ValidationResult validate(JsonObject input) {
        var violations = new ArrayList<Violation>();
        objects(input, POLICY).forEach(policy -> {
            var permissions = objects(policy, ODRL_PERMISSION_ATTRIBUTE);
            for (var i = 0; i < permissions.size(); i++) {
                var path = "policy/odrl:permission[%d]".formatted(i);
                var permission = permissions.get(i);
                checkRule(permission, "Permission", path, violations);
                forEach(objects(permission, ODRL_DUTY_ATTRIBUTE), path + "/odrl:duty", (duty, dutyPath) -> checkAllowedDuty(duty, dutyPath, violations));
            }
            forEach(objects(policy, ODRL_PROHIBITION_ATTRIBUTE), "policy/odrl:prohibition", (prohibition, path) -> {
                checkRule(prohibition, "Prohibition", path, violations);
                forEach(objects(prohibition, ODRL_REMEDY_ATTRIBUTE), path + "/odrl:remedy", (remedy, remedyPath) -> checkRule(remedy, "remedy", remedyPath, violations));
            });
            forEach(objects(policy, ODRL_OBLIGATION_ATTRIBUTE), "policy/odrl:obligation", (duty, path) -> checkAllowedDuty(duty, path, violations));
        });
        return violations.isEmpty() ? ValidationResult.success() : ValidationResult.failure(violations);
    }

    /**
     * A rule where delete and elapsedTime have no place: neither may appear in its action, refinements or constraints;
     * duties hanging off it (consequences, duties of a prohibition remedy) are checked the same way.
     */
    private void checkRule(JsonObject rule, String kind, String path, List<Violation> violations) {
        if (isDelete(rule)) {
            violations.add(violation(DELETE_MESSAGE.formatted(kind), path + "/" + ODRL_ACTION_ATTRIBUTE, COMPACT_DELETE));
        }
        scanRefinements(rule, path, violations);
        forEach(objects(rule, ODRL_CONSTRAINT_ATTRIBUTE), path + "/odrl:constraint", (constraint, constraintPath) -> scanConstraint(constraint, constraintPath, violations));
        forEach(objects(rule, ODRL_CONSEQUENCE_ATTRIBUTE), path + "/odrl:consequence", (child, childPath) -> checkRule(child, "consequence", childPath, violations));
        if (!"Permission".equals(kind)) {
            forEach(objects(rule, ODRL_DUTY_ATTRIBUTE), path + "/odrl:duty", (child, childPath) -> checkRule(child, "duty", childPath, violations));
        }
    }

    /**
     * A permission duty or an obligation: delete is allowed as its action, and a direct elapsedTime constraint only
     * when that action is delete. Consequences are checked as plain rules.
     */
    private void checkAllowedDuty(JsonObject duty, String path, List<Violation> violations) {
        var delete = isDelete(duty);
        scanRefinements(duty, path, violations);
        forEach(objects(duty, ODRL_CONSTRAINT_ATTRIBUTE), path + "/odrl:constraint", (constraint, constraintPath) -> {
            if (isElapsedTime(constraint)) {
                if (!delete) {
                    violations.add(violation(ELAPSED_TIME_MESSAGE, constraintPath, COMPACT_ELAPSED_TIME));
                }
            } else {
                scanConstraint(constraint, constraintPath, violations);
            }
        });
        forEach(objects(duty, ODRL_CONSEQUENCE_ATTRIBUTE), path + "/odrl:consequence", (child, childPath) -> checkRule(child, "consequence", childPath, violations));
    }

    /**
     * Rejects elapsedTime at any depth: the constraint itself or one nested in a logical constraint.
     */
    private void scanConstraint(JsonValue value, String path, List<Violation> violations) {
        if (value instanceof JsonArray array) {
            array.forEach(item -> scanConstraint(item, path, violations));
        } else if (value instanceof JsonObject object) {
            if (isElapsedTime(object)) {
                violations.add(violation(ELAPSED_TIME_MESSAGE, path, COMPACT_ELAPSED_TIME));
            }
            object.values().forEach(child -> scanConstraint(child, path, violations));
        }
    }

    private void scanRefinements(JsonObject rule, String path, List<Violation> violations) {
        objects(rule, ODRL_ACTION_ATTRIBUTE).forEach(action ->
                objects(action, ODRL_REFINEMENT_ATTRIBUTE).forEach(refinement ->
                        scanConstraint(refinement, path + "/odrl:action/odrl:refinement", violations)));
    }

    private static boolean isElapsedTime(JsonObject constraint) {
        return objects(constraint, ODRL_LEFT_OPERAND_ATTRIBUTE).stream()
                .flatMap(DeclaredTermsPlacementValidator::idOrValue)
                .anyMatch(v -> ELAPSED_TIME_CONSTRAINT.equals(v) || COMPACT_ELAPSED_TIME.equals(v));
    }

    private static boolean isDelete(JsonObject rule) {
        return objects(rule, ODRL_ACTION_ATTRIBUTE).stream()
                .flatMap(DeclaredTermsPlacementValidator::actionValues)
                .anyMatch(v -> DELETE_ACTION.equals(v) || COMPACT_DELETE.equals(v));
    }

    /**
     * The action values, in every shape EDC's action transformer reads: {@code @id}, {@code @value}, and the legacy
     * {@code odrl:type} / nested {@code odrl:action} objects.
     */
    private static Stream<String> actionValues(JsonObject action) {
        var nested = Stream.of(ODRL_ACTION_TYPE_ATTRIBUTE, ODRL_ACTION_ATTRIBUTE)
                .flatMap(key -> objects(action, key).stream())
                .flatMap(DeclaredTermsPlacementValidator::actionValues);
        return Stream.concat(idOrValue(action), nested);
    }

    private static Stream<String> idOrValue(JsonObject object) {
        return Stream.of(object.get("@id"), object.get("@value")).filter(v -> v instanceof JsonString).map(v -> ((JsonString) v).getString());
    }

    private static void forEach(List<JsonObject> items, String path, BiConsumer<JsonObject, String> consumer) {
        for (var i = 0; i < items.size(); i++) {
            consumer.accept(items.get(i), "%s[%d]".formatted(path, i));
        }
    }

    private static List<JsonObject> objects(JsonObject parent, String key) {
        var value = parent.get(key);
        if (value instanceof JsonArray array) {
            return array.stream().filter(JsonObject.class::isInstance).map(JsonValue::asJsonObject).toList();
        }
        return value instanceof JsonObject object ? List.of(object) : List.of();
    }
}
