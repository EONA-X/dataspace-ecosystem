package org.eclipse.dse.iam.policy;

import jakarta.json.Json;
import jakarta.json.JsonObject;
import org.eclipse.edc.jsonld.TitaniumJsonLd;
import org.eclipse.edc.spi.monitor.Monitor;
import org.eclipse.edc.validator.spi.ValidationResult;
import org.eclipse.edc.validator.spi.Violation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.StringReader;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * #1087: odrl:delete is accepted only as the action of a Duty. The validator runs on the expanded JSON-LD of a
 * policy definition, as the management API does; most cases go through the real JSON-LD expansion.
 */
class DeclaredTermsPlacementValidatorTest {

    private static final String CONTEXT = """
            "@context": {"@vocab": "https://w3id.org/edc/v0.0.1/ns/", "odrl": "http://www.w3.org/ns/odrl/2/"}""";

    private final DeclaredTermsPlacementValidator validator = new DeclaredTermsPlacementValidator();

    @Test
    void typeIsEdcPolicyDefinition() {
        assertThat(DeclaredTermsPlacementValidator.POLICY_DEFINITION_TYPE).isEqualTo("https://w3id.org/edc/v0.0.1/ns/PolicyDefinition");
    }

    @ParameterizedTest
    @ValueSource(strings = {"odrl:delete", "http://www.w3.org/ns/odrl/2/delete"})
    void permissionWithDeleteAction_isRejected(String action) {
        var result = validator.validate(expand(policy("\"odrl:permission\": [{\"odrl:action\": {\"@id\": \"" + action + "\"}}]")));

        assertRejected(result, "Permission");
    }

    @Test
    void permissionWithDeleteActionAndConstraint_isRejected() {
        var result = validator.validate(expand(policy("""
                "odrl:permission": [{
                  "odrl:action": {"@id": "odrl:delete"},
                  "odrl:constraint": {"odrl:leftOperand": {"@id": "odrl:elapsedTime"}, "odrl:operator": {"@id": "odrl:lteq"}, "odrl:rightOperand": "PT24H"}
                }]""")));

        assertRejected(result, "Permission");
    }

    @Test
    void permissionWithDeleteAmongSeveralActions_isRejected() {
        var result = validator.validate(expand(policy(
                "\"odrl:permission\": [{\"odrl:action\": [{\"@id\": \"odrl:use\"}, {\"@id\": \"odrl:delete\"}]}]")));

        assertRejected(result, "Permission");
    }

    @Test
    void prohibitionWithDeleteAction_isRejected() {
        var result = validator.validate(expand(policy("\"odrl:prohibition\": [{\"odrl:action\": {\"@id\": \"odrl:delete\"}}]")));

        assertRejected(result, "Prohibition");
    }

    @Test
    void deleteOnSecondPermission_isRejected() {
        var result = validator.validate(expand(policy("""
                "odrl:permission": [
                  {"odrl:action": {"@id": "odrl:use"}},
                  {"odrl:action": {"@id": "odrl:delete"}}
                ]""")));

        assertRejected(result, "Permission");
    }

    @Test
    void permissionDuty_withDeleteAction_isAccepted() {
        var result = validator.validate(expand(policy("""
                "odrl:permission": [{
                  "odrl:action": {"@id": "odrl:use"},
                  "odrl:duty": [{"odrl:action": {"@id": "odrl:delete"}}]
                }]""")));

        assertThat(result.succeeded()).as(describe(result)).isTrue();
    }

    @Test
    void obligation_withDeleteAction_isAccepted() {
        var result = validator.validate(expand(policy("\"odrl:obligation\": [{\"odrl:action\": {\"@id\": \"odrl:delete\"}}]")));

        assertThat(result.succeeded()).as(describe(result)).isTrue();
    }

    @Test
    void dutyConsequence_withDeleteAction_isRejected() {
        var result = validator.validate(expand(policy("""
                "odrl:obligation": [{
                  "odrl:action": {"@id": "odrl:use"},
                  "odrl:consequence": [{"odrl:action": {"@id": "odrl:delete"}}]
                }]""")));

        assertRejected(result, "consequence");
    }

    @Test
    void permissionDutyConsequence_withDeleteAction_isRejected() {
        var result = validator.validate(expand(policy("""
                "odrl:permission": [{
                  "odrl:action": {"@id": "odrl:use"},
                  "odrl:duty": [{"odrl:action": {"@id": "odrl:use"}, "odrl:consequence": [{"odrl:action": {"@id": "odrl:delete"}}]}]
                }]""")));

        assertRejected(result, "consequence");
    }

    @Test
    void prohibitionRemedy_withDeleteAction_isRejected() {
        var result = validator.validate(expand(policy("""
                "odrl:prohibition": [{
                  "odrl:action": {"@id": "odrl:distribute"},
                  "odrl:remedy": [{"odrl:action": {"@id": "odrl:delete"}}]
                }]""")));

        assertRejected(result, "remedy");
    }

    @Test
    void prohibitionDuty_withDeleteAction_isRejected() {
        var result = validator.validate(expand(policy("""
                "odrl:prohibition": [{
                  "odrl:action": {"@id": "odrl:distribute"},
                  "odrl:duty": [{"odrl:action": {"@id": "odrl:delete"}}]
                }]""")));

        assertRejected(result, "duty");
    }

    @Test
    void prohibitionDuty_withElapsedTimeConstraint_isRejected() {
        assertElapsedRejected(validator.validate(expand(policy("""
                "odrl:prohibition": [{
                  "odrl:action": {"@id": "odrl:distribute"},
                  "odrl:duty": [{"odrl:action": {"@id": "odrl:use"}, "odrl:constraint": %s}]
                }]""".formatted(ELAPSED)))));
    }

    @Test
    void prohibitionDuty_withDeleteAndElapsedTime_isRejectedOnBoth() {
        var result = validator.validate(expand(policy("""
                "odrl:prohibition": [{
                  "odrl:action": {"@id": "odrl:distribute"},
                  "odrl:duty": [{"odrl:action": {"@id": "odrl:delete"}, "odrl:constraint": %s}]
                }]""".formatted(ELAPSED))));

        assertRejected(result, "duty");
        assertThat(result.getFailure().getViolations()).extracting(Violation::message).anyMatch(m -> m.contains("odrl:elapsedTime"));
    }

    @Test
    void elapsedTime_asDirectConstraintOfPermissionDeleteDuty_isAccepted() {
        var result = validator.validate(expand(policy(permissionDuty("odrl:delete", ELAPSED))));

        assertThat(result.succeeded()).as(describe(result)).isTrue();
    }

    @Test
    void elapsedTime_asDirectConstraintOfDeleteObligation_isAccepted() {
        var result = validator.validate(expand(policy("\"odrl:obligation\": [{\"odrl:action\": {\"@id\": \"odrl:delete\"}, \"odrl:constraint\": " + ELAPSED + "}]")));

        assertThat(result.succeeded()).as(describe(result)).isTrue();
    }

    @Test
    void elapsedTime_onNonDeleteDuty_isRejected() {
        assertElapsedRejected(validator.validate(expand(policy(permissionDuty("odrl:use", ELAPSED)))));
    }

    @Test
    void elapsedTime_asPermissionConstraint_isRejected() {
        assertElapsedRejected(validator.validate(expand(policy(
                "\"odrl:permission\": [{\"odrl:action\": {\"@id\": \"odrl:use\"}, \"odrl:constraint\": " + ELAPSED + "}]"))));
    }

    @Test
    void elapsedTime_asProhibitionConstraint_isRejected() {
        assertElapsedRejected(validator.validate(expand(policy(
                "\"odrl:prohibition\": [{\"odrl:action\": {\"@id\": \"odrl:use\"}, \"odrl:constraint\": " + ELAPSED + "}]"))));
    }

    @Test
    void elapsedTime_inConsequenceOfDeleteDuty_isRejected() {
        assertElapsedRejected(validator.validate(expand(policy("""
                "odrl:obligation": [{
                  "odrl:action": {"@id": "odrl:delete"},
                  "odrl:consequence": [{"odrl:action": {"@id": "odrl:use"}, "odrl:constraint": %s}]
                }]""".formatted(ELAPSED)))));
    }

    @Test
    void elapsedTime_inRemedy_isRejected() {
        assertElapsedRejected(validator.validate(expand(policy("""
                "odrl:prohibition": [{
                  "odrl:action": {"@id": "odrl:distribute"},
                  "odrl:remedy": [{"odrl:action": {"@id": "odrl:use"}, "odrl:constraint": %s}]
                }]""".formatted(ELAPSED)))));
    }

    @Test
    void elapsedTime_inActionRefinement_isRejected() {
        assertElapsedRejected(validator.validate(expand(policy("""
                "odrl:permission": [{
                  "odrl:action": {"@id": "odrl:use", "odrl:refinement": %s}
                }]""".formatted(ELAPSED)))));
    }

    @Test
    void elapsedTime_inRefinementOfDeleteDutyAction_isRejected() {
        assertElapsedRejected(validator.validate(expand(policy("""
                "odrl:obligation": [{
                  "odrl:action": {"@id": "odrl:delete", "odrl:refinement": %s}
                }]""".formatted(ELAPSED)))));
    }

    @Test
    void elapsedTime_nestedInLogicalConstraint_isRejected() {
        assertElapsedRejected(validator.validate(expand(policy(
                "\"odrl:obligation\": [{\"odrl:action\": {\"@id\": \"odrl:delete\"}, \"odrl:constraint\": {\"odrl:and\": [%s]}}]".formatted(ELAPSED)))));
    }

    @Test
    void elapsedTime_inFullIriForm_isRejectedOnPermission() {
        assertElapsedRejected(validator.validate(expand(policy("""
                "odrl:permission": [{"odrl:action": {"@id": "odrl:use"}, "odrl:constraint": {
                  "odrl:leftOperand": {"@id": "http://www.w3.org/ns/odrl/2/elapsedTime"}, "odrl:operator": {"@id": "odrl:lteq"}, "odrl:rightOperand": "PT24H"}}]"""))));
    }

    @Test
    void permissionDutyDelete_withInvalidPermissionDeleteInSameDefinition_isRejected() {
        var result = validator.validate(expand(policy("""
                "odrl:permission": [
                  {"odrl:action": {"@id": "odrl:use"}, "odrl:duty": [{"odrl:action": {"@id": "odrl:delete"}}]},
                  {"odrl:action": {"@id": "odrl:delete"}}
                ]""")));

        assertRejected(result, "Permission");
    }

    @Test
    void otherActions_areAccepted() {
        var result = validator.validate(expand(policy("""
                "odrl:permission": [{"odrl:action": {"@id": "odrl:use"}}, {"odrl:action": {"@id": "odrl:transfer"}}],
                "odrl:prohibition": [{"odrl:action": {"@id": "odrl:distribute"}}]""")));

        assertThat(result.succeeded()).as(describe(result)).isTrue();
    }

    @Test
    void policyWithoutRules_isAccepted() {
        assertThat(validator.validate(expand(policy("\"odrl:profile\": \"x\""))).succeeded()).isTrue();
    }

    @Test
    void definitionWithoutPolicy_isAccepted() {
        var result = validator.validate(Json.createObjectBuilder().add("@id", "x").build());

        assertThat(result.succeeded()).as("EDC's own validator reports the missing policy").isTrue();
    }

    @Test
    void legacyActionObject_odrlType_isRejectedOnPermission() {
        // what EDC's JsonObjectToActionTransformer still reads for backward compatibility: odrl:type as a plain value
        var permission = Json.createObjectBuilder().add("http://www.w3.org/ns/odrl/2/action", Json.createArrayBuilder()
                .add(Json.createObjectBuilder().add("http://www.w3.org/ns/odrl/2/type", Json.createArrayBuilder()
                        .add(Json.createObjectBuilder().add("@value", "http://www.w3.org/ns/odrl/2/delete")))));
        var result = validator.validate(expandedDefinition("permission", permission));

        assertRejected(result, "Permission");
    }

    @Test
    void legacyActionObject_valueOnly_isRejectedOnProhibition() {
        var prohibition = Json.createObjectBuilder().add("http://www.w3.org/ns/odrl/2/action", Json.createArrayBuilder()
                .add(Json.createObjectBuilder().add("@value", "odrl:delete")));
        var result = validator.validate(expandedDefinition("prohibition", prohibition));

        assertRejected(result, "Prohibition");
    }

    @Test
    void legacyActionObject_odrlType_isAcceptedOnDuty() {
        var duty = Json.createObjectBuilder().add("http://www.w3.org/ns/odrl/2/action", Json.createArrayBuilder()
                .add(Json.createObjectBuilder().add("http://www.w3.org/ns/odrl/2/type", Json.createArrayBuilder()
                        .add(Json.createObjectBuilder().add("@value", "http://www.w3.org/ns/odrl/2/delete")))));
        var result = validator.validate(expandedDefinition("obligation", duty));

        assertThat(result.succeeded()).as(describe(result)).isTrue();
    }

    @Test
    void legacyNestedActionObject_isRejectedOnPermission_andAcceptedOnDuty() {
        // odrl:action as an object whose own odrl:action holds the type, the other legacy shape the transformer reads
        var action = Json.createObjectBuilder().add("http://www.w3.org/ns/odrl/2/action", Json.createArrayBuilder()
                .add(Json.createObjectBuilder().add("http://www.w3.org/ns/odrl/2/action", Json.createArrayBuilder()
                        .add(Json.createObjectBuilder().add("@value", "http://www.w3.org/ns/odrl/2/delete")))));

        assertRejected(validator.validate(expandedDefinition("permission", action)), "Permission");
        assertThat(validator.validate(expandedDefinition("obligation", action)).succeeded()).isTrue();
    }

    private static final String ELAPSED = """
            {"odrl:leftOperand": {"@id": "odrl:elapsedTime"}, "odrl:operator": {"@id": "odrl:lteq"}, "odrl:rightOperand": "PT24H"}""";

    private static String permissionDuty(String dutyAction, String constraint) {
        return """
                "odrl:permission": [{
                  "odrl:action": {"@id": "odrl:use"},
                  "odrl:duty": [{"odrl:action": {"@id": "%s"}, "odrl:constraint": %s}]
                }]""".formatted(dutyAction, constraint);
    }

    private static void assertElapsedRejected(ValidationResult result) {
        assertThat(result.failed()).isTrue();
        assertThat(result.getFailure().getViolations()).extracting(Violation::message)
                .anyMatch(m -> m.contains("odrl:elapsedTime") && m.contains("direct constraint") && m.contains("odrl:delete"));
    }

    private static void assertRejected(ValidationResult result, String ruleKind) {
        assertThat(result.failed()).isTrue();
        assertThat(result.getFailure().getViolations()).extracting(Violation::message)
                .anyMatch(m -> m.contains("odrl:delete") && m.contains("Duty") && m.contains("but was used on a " + ruleKind));
    }

    private static String describe(ValidationResult result) {
        return result.succeeded() ? "ok" : result.getFailure().getViolations().toString();
    }

    private static String policy(String rules) {
        return """
                {%s, "@type": "PolicyDefinition", "@id": "d",
                 "policy": {"@type": "odrl:Set", %s}}""".formatted(CONTEXT, rules);
    }

    private static JsonObject expand(String compact) {
        var jsonLd = new TitaniumJsonLd(mock(Monitor.class));
        var expanded = jsonLd.expand(Json.createReader(new StringReader(compact)).readObject());
        assertThat(expanded.succeeded()).as(expanded.succeeded() ? "ok" : expanded.getFailureDetail()).isTrue();
        return expanded.getContent();
    }

    /** Hand-written expanded definition with one rule of the given kind, mirroring what the management API validates. */
    private static JsonObject expandedDefinition(String kind, jakarta.json.JsonObjectBuilder rule) {
        var policy = Json.createObjectBuilder()
                .add("@type", Json.createArrayBuilder().add("http://www.w3.org/ns/odrl/2/Set"))
                .add("http://www.w3.org/ns/odrl/2/" + kind, Json.createArrayBuilder().add(rule));
        return Json.createObjectBuilder()
                .add("@id", "d")
                .add("@type", Json.createArrayBuilder().add("https://w3id.org/edc/v0.0.1/ns/PolicyDefinition"))
                .add("https://w3id.org/edc/v0.0.1/ns/policy", Json.createArrayBuilder().add(policy))
                .build();
    }
}
