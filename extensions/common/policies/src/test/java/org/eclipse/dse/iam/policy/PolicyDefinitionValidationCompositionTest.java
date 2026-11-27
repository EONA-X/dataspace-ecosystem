package org.eclipse.dse.iam.policy;

import jakarta.json.Json;
import jakarta.json.JsonObject;
import org.eclipse.edc.connector.controlplane.api.management.policy.v3.PolicyDefinitionApiV3Controller;
import org.eclipse.edc.connector.controlplane.api.management.policy.validation.PolicyDefinitionValidator;
import org.eclipse.edc.connector.controlplane.policy.spi.PolicyDefinition;
import org.eclipse.edc.connector.controlplane.services.spi.policydefinition.PolicyDefinitionService;
import org.eclipse.edc.jsonld.TitaniumJsonLd;
import org.eclipse.edc.participantcontext.single.spi.SingleParticipantContextSupplier;
import org.eclipse.edc.participantcontext.spi.types.ParticipantContext;
import org.eclipse.edc.runtime.core.validator.JsonObjectValidatorRegistryImpl;
import org.eclipse.edc.spi.monitor.Monitor;
import org.eclipse.edc.spi.result.Result;
import org.eclipse.edc.spi.result.ServiceResult;
import org.eclipse.edc.transform.spi.TypeTransformerRegistry;
import org.eclipse.edc.validator.spi.JsonObjectValidatorRegistry;
import org.eclipse.edc.validator.spi.ValidationResult;
import org.eclipse.edc.web.spi.exception.InvalidRequestException;
import org.eclipse.edc.web.spi.exception.ValidationFailureException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.StringReader;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.eclipse.dse.iam.policy.DeclaredTermsPlacementValidator.POLICY_DEFINITION_TYPE;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * #1087: our placement validator composed with EDC's own PolicyDefinitionValidator in a real
 * JsonObjectValidatorRegistryImpl (the registry merges the results), and the management API update path (PUT)
 * going through that registry in EDC's own controller.
 */
class PolicyDefinitionValidationCompositionTest {

    private static final String CONTEXT = """
            "@context": {"@vocab": "https://w3id.org/edc/v0.0.1/ns/", "odrl": "http://www.w3.org/ns/odrl/2/"}""";

    private static final String VALID_RULES = """
            "odrl:permission": [{"odrl:action": {"@id": "odrl:use"}, "odrl:duty": [{"odrl:action": {"@id": "odrl:delete"}}]}]""";
    private static final String DELETE_PERMISSION = """
            "odrl:permission": [{"odrl:action": {"@id": "odrl:delete"}}]""";

    private JsonObjectValidatorRegistry registry;

    @BeforeEach
    void setUp() {
        registry = new JsonObjectValidatorRegistryImpl();
        registry.register(POLICY_DEFINITION_TYPE, PolicyDefinitionValidator.instance());
        registry.register(POLICY_DEFINITION_TYPE, new DeclaredTermsPlacementValidator());
    }

    @Test
    void validDefinition_passesBothValidators() {
        var result = registry.validate(POLICY_DEFINITION_TYPE, expand(definition("odrl:Set", VALID_RULES)));

        assertThat(result.succeeded()).as(describe(result)).isTrue();
    }

    @Test
    void definitionInvalidForEdcOnly_isRejected() {
        // EDC requires odrl:Set; our validator has nothing to say about the type
        var input = expand(definition("odrl:Offer", VALID_RULES));

        assertThat(new DeclaredTermsPlacementValidator().validate(input).succeeded()).as("ours alone").isTrue();
        assertThat(PolicyDefinitionValidator.instance().validate(input).failed()).as("EDC alone").isTrue();
        assertThat(registry.validate(POLICY_DEFINITION_TYPE, input).failed()).as("composed").isTrue();
    }

    @Test
    void definitionInvalidForOursOnly_isRejected() {
        var input = expand(definition("odrl:Set", DELETE_PERMISSION));

        assertThat(PolicyDefinitionValidator.instance().validate(input).succeeded()).as("EDC alone").isTrue();
        assertThat(new DeclaredTermsPlacementValidator().validate(input).failed()).as("ours alone").isTrue();
        var result = registry.validate(POLICY_DEFINITION_TYPE, input);
        assertThat(result.failed()).as("composed").isTrue();
        assertThat(result.getFailure().getViolations()).anyMatch(v -> v.message().contains("odrl:delete"));
    }

    @Test
    void definitionInvalidForBoth_reportsBothViolations() {
        var result = registry.validate(POLICY_DEFINITION_TYPE, expand(definition("odrl:Offer", DELETE_PERMISSION)));

        assertThat(result.failed()).isTrue();
        assertThat(result.getFailure().getViolations()).hasSizeGreaterThanOrEqualTo(2);
    }

    @Test
    void put_updateWithDeleteAsPermissionAction_isRejectedBeforeTransformationAndService() {
        var service = mock(PolicyDefinitionService.class);
        var transformers = mock(TypeTransformerRegistry.class);
        var controller = new PolicyDefinitionApiV3Controller(mock(Monitor.class), transformers, service, registry, mock(SingleParticipantContextSupplier.class));

        assertThatThrownBy(() -> controller.updatePolicyDefinitionV3("d", expand(definition("odrl:Set", DELETE_PERMISSION))))
                .isInstanceOf(ValidationFailureException.class)
                .hasMessageContaining("odrl:delete");

        verifyNoInteractions(service, transformers);
    }

    @Test
    void put_updateWithValidDefinition_passesValidationAndReachesTransformation() {
        var service = mock(PolicyDefinitionService.class);
        var transformers = mock(TypeTransformerRegistry.class);
        when(transformers.transform(any(), org.mockito.ArgumentMatchers.eq(PolicyDefinition.class))).thenReturn(Result.failure("stop here"));
        // Since EDC 0.16 the update path resolves the participant context before transforming the input.
        var participantContextSupplier = mock(SingleParticipantContextSupplier.class);
        when(participantContextSupplier.get()).thenReturn(ServiceResult.success(mock(ParticipantContext.class)));
        var controller = new PolicyDefinitionApiV3Controller(mock(Monitor.class), transformers, service, registry, participantContextSupplier);

        assertThatThrownBy(() -> controller.updatePolicyDefinitionV3("d", expand(definition("odrl:Set", VALID_RULES))))
                .isInstanceOf(InvalidRequestException.class);

        verify(transformers).transform(any(), org.mockito.ArgumentMatchers.eq(PolicyDefinition.class));
        verifyNoInteractions(service);
    }

    private static String definition(String policyType, String rules) {
        return """
                {%s, "@type": "PolicyDefinition", "@id": "d",
                 "policy": {"@type": "%s", %s}}""".formatted(CONTEXT, policyType, rules);
    }

    private static JsonObject expand(String compact) {
        var expanded = new TitaniumJsonLd(mock(Monitor.class)).expand(Json.createReader(new StringReader(compact)).readObject());
        assertThat(expanded.succeeded()).as(expanded.succeeded() ? "ok" : expanded.getFailureDetail()).isTrue();
        return expanded.getContent();
    }

    private static String describe(ValidationResult result) {
        return result.succeeded() ? "ok" : result.getFailure().getViolations().toString();
    }
}
