package org.eclipse.dse.iam.policy;

import jakarta.json.Json;
import org.eclipse.edc.connector.controlplane.catalog.spi.policy.CatalogPolicyContext;
import org.eclipse.edc.connector.controlplane.contract.spi.policy.ContractNegotiationPolicyContext;
import org.eclipse.edc.connector.controlplane.contract.spi.policy.TransferProcessPolicyContext;
import org.eclipse.edc.connector.controlplane.transform.odrl.OdrlTransformersFactory;
import org.eclipse.edc.iam.verifiablecredentials.spi.model.CredentialSubject;
import org.eclipse.edc.iam.verifiablecredentials.spi.model.Issuer;
import org.eclipse.edc.iam.verifiablecredentials.spi.model.VerifiableCredential;
import org.eclipse.edc.jsonld.TitaniumJsonLd;
import org.eclipse.edc.jsonld.spi.JsonLd;
import org.eclipse.edc.participant.spi.ParticipantAgent;
import org.eclipse.edc.participant.spi.ParticipantIdMapper;
import org.eclipse.edc.policy.engine.PolicyEngineImpl;
import org.eclipse.edc.policy.engine.RuleBindingRegistryImpl;
import org.eclipse.edc.policy.engine.ScopeFilter;
import org.eclipse.edc.policy.engine.spi.PolicyContext;
import org.eclipse.edc.policy.engine.spi.PolicyEngine;
import org.eclipse.edc.policy.engine.spi.RuleBindingRegistry;
import org.eclipse.edc.policy.engine.validation.RuleValidator;
import org.eclipse.edc.policy.model.Action;
import org.eclipse.edc.policy.model.AtomicConstraint;
import org.eclipse.edc.policy.model.Constraint;
import org.eclipse.edc.policy.model.Duty;
import org.eclipse.edc.policy.model.LiteralExpression;
import org.eclipse.edc.policy.model.Operator;
import org.eclipse.edc.policy.model.Permission;
import org.eclipse.edc.policy.model.Policy;
import org.eclipse.edc.policy.model.Prohibition;
import org.eclipse.edc.runtime.metamodel.annotation.Inject;
import org.eclipse.edc.spi.monitor.Monitor;
import org.eclipse.edc.spi.result.Result;
import org.eclipse.edc.spi.system.ServiceExtensionContext;
import org.eclipse.edc.transform.TypeTransformerRegistryImpl;
import org.eclipse.edc.validator.spi.JsonObjectValidatorRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mockito;

import java.io.StringReader;
import java.lang.reflect.Field;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static java.util.Collections.emptyMap;
import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.dse.iam.policy.CatalogDiscoveryPolicyContext.CATALOG_DISCOVERY_SCOPE;
import static org.eclipse.dse.iam.policy.CredentialsUtils.VC_CLAIM;
import static org.eclipse.dse.iam.policy.PolicyConstants.MEMBERSHIP_CONSTRAINT;
import static org.eclipse.dse.iam.policy.PolicyConstants.MEMBERSHIP_CREDENTIAL_TYPE;
import static org.eclipse.edc.connector.controlplane.catalog.spi.policy.CatalogPolicyContext.CATALOG_SCOPE;
import static org.eclipse.edc.connector.controlplane.contract.spi.policy.ContractNegotiationPolicyContext.NEGOTIATION_SCOPE;
import static org.eclipse.edc.connector.controlplane.contract.spi.policy.TransferProcessPolicyContext.TRANSFER_SCOPE;
import static org.eclipse.edc.connector.policy.monitor.spi.PolicyMonitorContext.POLICY_MONITOR_SCOPE;
import static org.eclipse.edc.jsonld.spi.PropertyAndTypeNames.ODRL_USE_ACTION_ATTRIBUTE;
import static org.eclipse.edc.policy.context.request.spi.RequestCatalogPolicyContext.CATALOGING_REQUEST_SCOPE;
import static org.eclipse.edc.policy.context.request.spi.RequestContractNegotiationPolicyContext.CONTRACT_NEGOTIATION_REQUEST_SCOPE;
import static org.eclipse.edc.policy.context.request.spi.RequestTransferProcessPolicyContext.TRANSFER_PROCESS_REQUEST_SCOPE;
import static org.eclipse.edc.policy.engine.spi.PolicyEngine.ALL_SCOPES;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isA;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * #1087: odrl:delete (action) and odrl:elapsedTime (left operand, xsd:duration) are declared, not evaluated, on
 * duties only. Policy validation accepts "delete the data within PT24H" and every evaluated scope ignores it.
 * Nothing here references a new production symbol (full IRIs as strings; the declared context already exists from
 * #1064), so the test compiles before the implementation and is red for the unbound-term findings.
 */
class DeclaredElapsedTimeTest {

    private static final String STABLE_NS = "https://eona-x.eu/vocabulary/odrl-profile#";
    private static final String DECLARED_SCOPE = "eox.profile.declared";
    private static final String FUTURE_SCOPE = "some.future.scope";
    private static final String ODRL = "http://www.w3.org/ns/odrl/2/";
    private static final String DELETE = ODRL + "delete";
    private static final String ELAPSED_TIME = ODRL + "elapsedTime";
    private static final String PT24H = "PT24H";

    private static final List<String> EVALUATED_SCOPES = List.of(CATALOG_SCOPE, NEGOTIATION_SCOPE, TRANSFER_SCOPE,
            CATALOG_DISCOVERY_SCOPE, POLICY_MONITOR_SCOPE, CATALOGING_REQUEST_SCOPE, CONTRACT_NEGOTIATION_REQUEST_SCOPE,
            TRANSFER_PROCESS_REQUEST_SCOPE);

    private PolicyEngine policyEngine;
    private RuleBindingRegistry ruleBindingRegistry;

    static Stream<Arguments> scopesAndShapes() {
        return Stream.of(CATALOG_SCOPE, NEGOTIATION_SCOPE, TRANSFER_SCOPE, CATALOG_DISCOVERY_SCOPE)
                .flatMap(scope -> Stream.of("duty", "obligation").map(shape -> Arguments.of(scope, shape)));
    }

    @BeforeEach
    void setUp() throws Exception {
        ruleBindingRegistry = new RuleBindingRegistryImpl();
        policyEngine = new PolicyEngineImpl(new ScopeFilter(ruleBindingRegistry), new RuleValidator(ruleBindingRegistry));

        var extension = new PolicyEvaluationExtension();
        setField(extension, "policyEngine", policyEngine);
        setField(extension, "ruleBindingRegistry", ruleBindingRegistry);
        setField(extension, "jsonLdService", mock(JsonLd.class));
        setField(extension, "monitor", mock(Monitor.class));
        setField(extension, "validatorRegistry", mock(JsonObjectValidatorRegistry.class));
        extension.initialize(mock(ServiceExtensionContext.class, Mockito.RETURNS_DEEP_STUBS));
    }

    @ParameterizedTest
    @ValueSource(strings = {"duty", "obligation"})
    void validate_deleteDutyWithElapsedTime_isAccepted(String shape) {
        var result = policyEngine.validate(shape(shape, Operator.LEQ, PT24H));

        assertThat(result.succeeded()).as(detail(result)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"PT24H", "P1Y2M", "P30D", "P1Y2M3DT4H5M6.7S", "PT0S"})
    void validate_elapsedTime_xsdDurations_areAccepted(String right) {
        var result = policyEngine.validate(shape("duty", Operator.LEQ, right));

        assertThat(result.succeeded()).as(detail(result)).isTrue();
    }

    @ParameterizedTest
    @EnumSource(value = Operator.class, names = {"LT", "LEQ"})
    void validate_elapsedTime_ltLteq_areAccepted(Operator operator) {
        var result = policyEngine.validate(shape("duty", operator, PT24H));

        assertThat(result.succeeded()).as(detail(result)).isTrue();
    }

    @ParameterizedTest
    @EnumSource(value = Operator.class, names = {"EQ", "NEQ", "GT", "GEQ", "IN", "HAS_PART", "IS_A", "IS_ALL_OF", "IS_ANY_OF", "IS_NONE_OF"})
    void validate_elapsedTime_otherOperators_areRejected(Operator operator) {
        var twin = policyEngine.validate(shape("duty", Operator.LEQ, PT24H));
        var result = policyEngine.validate(shape("duty", operator, PT24H));

        assertThat(twin.succeeded()).as("LEQ twin: " + detail(twin)).isTrue();
        assertThat(result.failed()).isTrue();
        assertThat(result.getFailureMessages()).anyMatch(m -> m.contains("operator")).noneMatch(m -> m.contains("not bound"));
    }

    @Test
    void validate_nullOperator_failsWithoutThrowing() {
        var result = new ElapsedTimeConstraintFunction<Duty>().validate(ELAPSED_TIME, null, PT24H, null);

        assertThat(result.failed()).isTrue();
        assertThat(result.getFailureMessages()).anyMatch(m -> m.contains("operator"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"24h", "", "http://www.w3.org/2001/XMLSchema#duration", "P", "PT", "P1DT", "pt24h", " PT24H",
            "P1W", "P1.5D", "PT24.H", "-P1D"})
    @NullSource
    void validate_elapsedTime_nonDurationRightOperand_isRejected(String right) {
        assertDurationRejected(right);
    }

    @Test
    void validate_elapsedTime_nonStringRightOperand_isRejected() {
        assertDurationRejected(24);
        assertDurationRejected(List.of(PT24H));
        assertDurationRejected(Map.of("@value", PT24H));
    }

    @ParameterizedTest
    @ValueSource(strings = {ODRL + "use", DELETE})
    void validate_elapsedTimeOnPermission_isRejected(String actionType) {
        var permission = Permission.Builder.newInstance().action(action(actionType))
                .constraint(atomic(ELAPSED_TIME, Operator.LEQ, PT24H)).build();
        var result = policyEngine.validate(Policy.Builder.newInstance().permission(permission).build());

        assertThat(result.failed()).isTrue();
        assertThat(result.getFailureMessages()).anyMatch(m -> m.contains("not bound to any functions")).noneMatch(m -> m.contains("not bound to any scopes"));
    }

    @Test
    void validate_elapsedTimeOnProhibition_isRejected() {
        var prohibition = Prohibition.Builder.newInstance().action(action(ODRL_USE_ACTION_ATTRIBUTE))
                .constraint(atomic(ELAPSED_TIME, Operator.LEQ, PT24H)).build();
        var result = policyEngine.validate(Policy.Builder.newInstance().prohibition(prohibition).build());

        assertThat(result.failed()).isTrue();
        assertThat(result.getFailureMessages()).anyMatch(m -> m.contains("not bound to any functions")).noneMatch(m -> m.contains("not bound to any scopes"));
    }

    @ParameterizedTest
    @ValueSource(strings = {DELETE, ELAPSED_TIME})
    void deleteAndElapsedTime_boundToDeclaredScopeOnly(String iri) {
        assertThat(ruleBindingRegistry.isInScope(iri, DECLARED_SCOPE)).as("declared scope").isTrue();
        EVALUATED_SCOPES.forEach(scope -> assertThat(ruleBindingRegistry.isInScope(iri, scope)).as(scope).isFalse());
        assertThat(ruleBindingRegistry.isInScope(iri, ALL_SCOPES)).as(ALL_SCOPES).isFalse();
        assertThat(ruleBindingRegistry.isInScope(iri, FUTURE_SCOPE)).as(FUTURE_SCOPE).isFalse();
    }

    /** Guard, green before and after: an over-broad binding on the ODRL namespace must not appear. */
    @ParameterizedTest
    @ValueSource(strings = {ODRL + "read", ODRL + "archive", ODRL + "annotate", ODRL + "dateTime", ODRL + "elapsedTime2"})
    void declaredScope_doesNotBindOtherOdrlTerms(String iri) {
        assertThat(ruleBindingRegistry.isInScope(iri, DECLARED_SCOPE)).isFalse();
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("scopesAndShapes")
    void evaluate_storedElapsedTimeDuty_filteredOutOfEvaluatedScopes(String scope, String shape) {
        var policy = shape(shape, Operator.LEQ, PT24H);
        var stored = policyEngine.validate(policy);
        assertThat(stored.succeeded()).as("stored: " + detail(stored)).isTrue();

        var fullMemberContext = context(scope, fullMember());
        var permitted = policyEngine.evaluate(policy, fullMemberContext);
        assertThat(permitted.succeeded()).as("FullMember: " + detail(permitted)).isTrue();
        assertThat(fullMemberContext.getProblems()).noneMatch(p -> p.contains("not evaluated"));

        var denied = policyEngine.evaluate(policy, context(scope, emptyMap()));
        assertThat(denied.failed()).as("no MembershipCredential").isTrue();
        if (CATALOG_SCOPE.equals(scope)) {
            assertThat(detail(denied)).contains("Membership");
        }
        assertThat(detail(denied)).doesNotContain("elapsedTime").doesNotContain("delete");
    }

    @ParameterizedTest
    @ValueSource(strings = {"duty", "obligation"})
    void evaluate_inDeclaredContext_isTripwire(String shape) throws Exception {
        var context = declaredContext();

        // the use permission of shape() is filtered out of the declared scope (odrl:use is not bound to it), taking its
        // duty with it; the tripwire needs the duty on a permission whose action is itself declared
        var duty = Duty.Builder.newInstance().action(action(DELETE)).constraint(atomic(ELAPSED_TIME, Operator.LEQ, PT24H)).build();
        var policy = "duty".equals(shape)
                ? Policy.Builder.newInstance().permission(Permission.Builder.newInstance().action(action(DELETE)).duty(duty).build()).build()
                : Policy.Builder.newInstance().duty(duty).build();

        var result = policyEngine.evaluate(policy, context);

        assertThat(result.failed()).isTrue();
        assertThat(context.getProblems()).anyMatch(p -> p.contains("not evaluated"));
    }

    @Test
    void validate_elapsedTimeOnUseDuty_isRejected() {
        var duty = Duty.Builder.newInstance().action(action(ODRL + "use")).constraint(atomic(ELAPSED_TIME, Operator.LEQ, PT24H)).build();
        var policy = Policy.Builder.newInstance().permission(Permission.Builder.newInstance().action(action(ODRL_USE_ACTION_ATTRIBUTE)).duty(duty).build()).build();

        var result = policyEngine.validate(policy);

        assertThat(result.failed()).isTrue();
        assertThat(result.getFailureMessages()).anyMatch(m -> m.contains("odrl:delete") && m.contains("duty")).noneMatch(m -> m.contains("not bound"));
    }

    @Test
    void validate_elapsedTimeOnObligationWithoutAction_isRejected() {
        var result = new ElapsedTimeConstraintFunction<Duty>().validate(ELAPSED_TIME, Operator.LEQ, PT24H, Duty.Builder.newInstance().build());

        assertThat(result.failed()).isTrue();
        assertThat(result.getFailureMessages()).anyMatch(m -> m.contains("odrl:delete"));
    }

    @Test
    void validate_elapsedTimeWithoutRule_failsWithoutThrowing() {
        var result = new ElapsedTimeConstraintFunction<Duty>().validate(ELAPSED_TIME, Operator.LEQ, PT24H, null);

        assertThat(result.failed()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"PT0S", "P0D", "PT0.0S", "P0Y0M0DT0H0M0S"})
    void validate_ltWithZeroDuration_isRejected(String zero) {
        var result = policyEngine.validate(shape("duty", Operator.LT, zero));

        assertThat(result.failed()).isTrue();
        assertThat(result.getFailureMessages()).anyMatch(m -> m.contains("odrl:lt") && m.contains("positive")).noneMatch(m -> m.contains("not bound"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"-PT0S", "-P0D", "-PT0.0S", "-P0Y0M0DT0H0M0S", "-PT1S"})
    void validate_rightOperandStartingWithMinus_isRejected(String right) {
        assertThat(policyEngine.validate(shape("duty", Operator.LEQ, "PT0S")).succeeded()).as("positive twin").isTrue();
        assertDurationRejected(right);
    }

    @ParameterizedTest
    @ValueSource(strings = {"PT0S", "P0D", "PT0.0S"})
    void validate_lteqWithZeroDuration_isAccepted(String zero) {
        var result = policyEngine.validate(shape("duty", Operator.LEQ, zero));

        assertThat(result.succeeded()).as(detail(result)).isTrue();
    }

    @Test
    void validate_ltWithPositiveDuration_isAccepted() {
        assertThat(policyEngine.validate(shape("duty", Operator.LT, "PT1S")).succeeded()).isTrue();
    }

    @Test
    void validate_rightOperandLongerThan64Chars_isRejectedBeforeParsing() {
        var valid64 = "PT" + "1".repeat(61) + "S";
        var tooLong = "PT" + "1".repeat(62) + "S";
        assertThat(valid64).hasSize(64);

        assertThat(policyEngine.validate(shape("duty", Operator.LEQ, valid64)).succeeded()).as("64 chars").isTrue();
        var result = policyEngine.validate(shape("duty", Operator.LEQ, tooLong));
        assertThat(result.failed()).isTrue();
        assertThat(result.getFailureMessages()).anyMatch(m -> m.contains("64"));
    }

    @Test
    void validatorRegistry_isRequiredInjection() throws Exception {
        var inject = PolicyEvaluationExtension.class.getDeclaredField("validatorRegistry").getAnnotation(Inject.class);

        assertThat(inject).isNotNull();
        assertThat(inject.required()).isTrue();
    }

    /**
     * README: the typed literal {"@value": "PT24H", "@type": "xsd:duration"} is accepted on input. Real JSON-LD
     * expansion, our placement validator, EDC's ODRL transformers (which keep the @value only) and the policy engine.
     */
    @Test
    void typedLiteralRightOperand_isAcceptedAndBecomesPlainString() {
        var compact = """
                {"@context": {"@vocab": "https://w3id.org/edc/v0.0.1/ns/", "odrl": "http://www.w3.org/ns/odrl/2/"},
                 "@type": "PolicyDefinition", "@id": "d",
                 "policy": {"@type": "odrl:Set", "odrl:permission": [{
                   "odrl:action": {"@id": "odrl:use"},
                   "odrl:duty": [{"odrl:action": {"@id": "odrl:delete"}, "odrl:constraint": {
                     "odrl:leftOperand": {"@id": "odrl:elapsedTime"}, "odrl:operator": {"@id": "odrl:lteq"},
                     "odrl:rightOperand": {"@value": "PT24H", "@type": "http://www.w3.org/2001/XMLSchema#duration"}}}]}]}}""";
        var expanded = new TitaniumJsonLd(mock(Monitor.class)).expand(Json.createReader(new StringReader(compact)).readObject());
        assertThat(expanded.succeeded()).as(expanded.succeeded() ? "ok" : expanded.getFailureDetail()).isTrue();
        var definition = expanded.getContent();

        var placement = new DeclaredTermsPlacementValidator().validate(definition);
        assertThat(placement.succeeded()).as(placement.succeeded() ? "ok" : placement.getFailure().getViolations().toString()).isTrue();

        var registry = new TypeTransformerRegistryImpl(mock(Monitor.class));
        OdrlTransformersFactory.jsonObjectToOdrlTransformers(mock(ParticipantIdMapper.class)).forEach(registry::register);
        var policyJson = definition.getJsonArray("https://w3id.org/edc/v0.0.1/ns/policy").getJsonObject(0);
        var policy = registry.transform(policyJson, Policy.class);
        assertThat(policy.succeeded()).as(policy.succeeded() ? "ok" : policy.getFailureDetail()).isTrue();

        var constraint = (AtomicConstraint) policy.getContent().getPermissions().get(0).getDuties().get(0).getConstraints().get(0);
        assertThat(((LiteralExpression) constraint.getRightExpression()).getValue()).isEqualTo("PT24H");
        var validated = policyEngine.validate(policy.getContent());
        assertThat(validated.succeeded()).as(detail(validated)).isTrue();
    }

    /**
     * odrl:delete is binding-agnostic per rule kind, so it is rejected on a Permission or a Prohibition by the policy
     * definition validator (DeclaredTermsPlacementValidator, registered by the extension), not by bindings.
     */
    @Test
    void extension_registersDeletePlacementValidatorForPolicyDefinitions() throws Exception {
        var registry = mock(JsonObjectValidatorRegistry.class);
        var extension = new PolicyEvaluationExtension();
        setField(extension, "policyEngine", policyEngine);
        setField(extension, "ruleBindingRegistry", new RuleBindingRegistryImpl());
        setField(extension, "jsonLdService", mock(JsonLd.class));
        setField(extension, "monitor", mock(Monitor.class));
        setField(extension, "validatorRegistry", registry);

        extension.initialize(mock(ServiceExtensionContext.class, Mockito.RETURNS_DEEP_STUBS));

        verify(registry).register(eq("https://w3id.org/edc/v0.0.1/ns/PolicyDefinition"), isA(DeclaredTermsPlacementValidator.class));
    }

    /**
     * Residual fail-open, see backlog #1065: the management API rejects odrl:delete as a Permission or Prohibition
     * action (DeclaredTermsPlacementValidator), but at engine level binding is per IRI, so a definition that reaches
     * the engine another way (direct service or store calls, definitions stored before the validator, the
     * /policydefinitions/{id}/validate endpoint) still validates and is dropped whole at evaluation.
     */
    @Test
    void engineLevel_deletePermissionAndProhibition_stillValidateAndAreDropped_seeBacklog1065() {
        var claim = atomic(STABLE_NS + "GenericClaim.$.MembershipCredential.membership.membershipType", Operator.EQ, "NeverMatches");
        var deletePermission = Policy.Builder.newInstance().permission(Permission.Builder.newInstance()
                .action(action(DELETE)).constraint(claim).build()).build();

        var stored = policyEngine.validate(deletePermission);
        assertThat(stored.succeeded()).as("validates: " + detail(stored)).isTrue();
        assertThat(policyEngine.evaluate(deletePermission, context(NEGOTIATION_SCOPE, fullMember())).succeeded())
                .as("claim gate ignored").isTrue();

        var membership = atomic(STABLE_NS + MEMBERSHIP_CONSTRAINT, Operator.EQ, MembershipConstraintFunction.ACTIVE);
        var withProhibition = Policy.Builder.newInstance()
                .permission(Permission.Builder.newInstance().action(action(ODRL_USE_ACTION_ATTRIBUTE)).constraint(membership).build())
                .prohibition(Prohibition.Builder.newInstance().action(action(DELETE)).build())
                .build();
        var storedProhibition = policyEngine.validate(withProhibition);
        assertThat(storedProhibition.succeeded()).as("validates: " + detail(storedProhibition)).isTrue();
        assertThat(policyEngine.evaluate(withProhibition, context(NEGOTIATION_SCOPE, fullMember())).succeeded())
                .as("FullMember permitted").isTrue();
    }

    private void assertDurationRejected(Object right) {
        var result = policyEngine.validate(shape("duty", Operator.LEQ, right));

        assertThat(result.failed()).isTrue();
        assertThat(result.getFailureMessages()).anyMatch(m -> m.contains("duration")).noneMatch(m -> m.contains("not bound"));
    }

    /** Permission use + Membership EQ active, with the delete duty on the permission or at policy level. */
    private static Policy shape(String shape, Operator operator, Object right) {
        var membership = atomic(STABLE_NS + MEMBERSHIP_CONSTRAINT, Operator.EQ, MembershipConstraintFunction.ACTIVE);
        var permission = Permission.Builder.newInstance().action(action(ODRL_USE_ACTION_ATTRIBUTE)).constraint(membership);
        var policy = Policy.Builder.newInstance();
        var duty = Duty.Builder.newInstance().action(action(DELETE)).constraint(atomic(ELAPSED_TIME, operator, right)).build();
        switch (shape) {
            case "duty" -> permission.duty(duty);
            case "obligation" -> policy.duty(duty);
            default -> throw new IllegalArgumentException(shape);
        }
        return policy.permission(permission.build()).build();
    }

    private static Constraint atomic(String leftOperand, Operator operator, Object right) {
        return AtomicConstraint.Builder.newInstance()
                .leftExpression(new LiteralExpression(leftOperand))
                .operator(operator)
                .rightExpression(new LiteralExpression(right))
                .build();
    }

    private static Action action(String type) {
        return Action.Builder.newInstance().type(type).build();
    }

    private static PolicyContext declaredContext() {
        return new DeclaredTermsPolicyContext();
    }

    private static PolicyContext context(String scope, Map<String, Object> claims) {
        var agent = new ParticipantAgent("did:web:test-participant", claims, emptyMap());
        return switch (scope) {
            case CATALOG_SCOPE -> new CatalogPolicyContext(agent);
            case NEGOTIATION_SCOPE -> new ContractNegotiationPolicyContext(agent);
            case TRANSFER_SCOPE -> new TransferProcessPolicyContext(agent, null, Instant.now());
            case CATALOG_DISCOVERY_SCOPE -> new CatalogDiscoveryPolicyContext(agent);
            default -> throw new IllegalArgumentException(scope);
        };
    }

    private static Map<String, Object> fullMember() {
        var membership = VerifiableCredential.Builder.newInstance()
                .type(MEMBERSHIP_CREDENTIAL_TYPE)
                .issuer(new Issuer("did:web:issuer"))
                .issuanceDate(Instant.now())
                .credentialSubject(CredentialSubject.Builder.newInstance()
                        .claims(Map.of("membership", Map.of("membershipType", "FullMember"))).id("did:web:subject").build())
                .build();
        return Map.of(VC_CLAIM, List.of(membership));
    }

    private static String detail(Result<Void> result) {
        return result.succeeded() ? "ok" : result.getFailureDetail();
    }

    private static void setField(Object target, String fieldName, Object value) throws Exception {
        Field field = PolicyEvaluationExtension.class.getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(target, value);
    }
}
