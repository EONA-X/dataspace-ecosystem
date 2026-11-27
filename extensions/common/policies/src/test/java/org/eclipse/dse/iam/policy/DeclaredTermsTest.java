package org.eclipse.dse.iam.policy;

import org.eclipse.edc.connector.controlplane.catalog.spi.policy.CatalogPolicyContext;
import org.eclipse.edc.connector.controlplane.contract.spi.policy.ContractNegotiationPolicyContext;
import org.eclipse.edc.connector.controlplane.contract.spi.policy.TransferProcessPolicyContext;
import org.eclipse.edc.iam.verifiablecredentials.spi.model.CredentialSubject;
import org.eclipse.edc.iam.verifiablecredentials.spi.model.Issuer;
import org.eclipse.edc.iam.verifiablecredentials.spi.model.VerifiableCredential;
import org.eclipse.edc.jsonld.spi.JsonLd;
import org.eclipse.edc.participant.spi.ParticipantAgent;
import org.eclipse.edc.policy.engine.PolicyEngineImpl;
import org.eclipse.edc.policy.engine.RuleBindingRegistryImpl;
import org.eclipse.edc.policy.engine.ScopeFilter;
import org.eclipse.edc.policy.engine.spi.PolicyContext;
import org.eclipse.edc.policy.engine.spi.PolicyContextImpl;
import org.eclipse.edc.policy.engine.spi.PolicyEngine;
import org.eclipse.edc.policy.engine.spi.RuleBindingRegistry;
import org.eclipse.edc.policy.engine.validation.RuleValidator;
import org.eclipse.edc.policy.model.Action;
import org.eclipse.edc.policy.model.AndConstraint;
import org.eclipse.edc.policy.model.AtomicConstraint;
import org.eclipse.edc.policy.model.Constraint;
import org.eclipse.edc.policy.model.Duty;
import org.eclipse.edc.policy.model.LiteralExpression;
import org.eclipse.edc.policy.model.Operator;
import org.eclipse.edc.policy.model.Permission;
import org.eclipse.edc.policy.model.Policy;
import org.eclipse.edc.policy.model.Prohibition;
import org.eclipse.edc.spi.monitor.Monitor;
import org.eclipse.edc.spi.result.Result;
import org.eclipse.edc.spi.system.ServiceExtensionContext;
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

import java.lang.reflect.Field;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static java.util.Collections.emptyMap;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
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
import static org.mockito.Mockito.mock;

/**
 * #1064: odrl:reviewPolicy and eox-policy:acceptedTerms are declared, not evaluated. Policy validation (what the
 * management API runs on create and update) accepts them, and every evaluated scope ignores them. The pure-evaluation
 * cases first require the policy to be storable, so that they cannot pass while the management API rejects it.
 * Nothing here references a new symbol: the declared context is created by reflection, so the test compiles before
 * the implementation exists.
 */
class DeclaredTermsTest {

    private static final String LEGACY_NS = "https://w3id.org/eonax/policy/";
    private static final String STABLE_NS = "https://eona-x.eu/vocabulary/odrl-profile#";
    private static final String ACCEPTED_TERMS = "acceptedTerms";
    private static final String DECLARED_SCOPE = "eox.profile.declared";
    private static final String DECLARED_CONTEXT = "org.eclipse.dse.iam.policy.DeclaredTermsPolicyContext";
    private static final String REVIEW_POLICY = "http://www.w3.org/ns/odrl/2/reviewPolicy";
    private static final String FUTURE_SCOPE = "some.future.scope";
    private static final String TERMS_IRI = "https://eona-x.eu/terms/tdac/v1";

    private static final List<String> EVALUATED_SCOPES = List.of(CATALOG_SCOPE, NEGOTIATION_SCOPE, TRANSFER_SCOPE,
            CATALOG_DISCOVERY_SCOPE, POLICY_MONITOR_SCOPE, CATALOGING_REQUEST_SCOPE, CONTRACT_NEGOTIATION_REQUEST_SCOPE,
            TRANSFER_PROCESS_REQUEST_SCOPE);

    private PolicyEngine policyEngine;
    private RuleBindingRegistry ruleBindingRegistry;

    static Stream<Arguments> scopesAndShapes() {
        return Stream.of(CATALOG_SCOPE, NEGOTIATION_SCOPE, TRANSFER_SCOPE, CATALOG_DISCOVERY_SCOPE)
                .flatMap(scope -> Stream.of(STABLE_NS, LEGACY_NS)
                        .flatMap(ns -> Stream.of("duty", "obligation", "constraint")
                                .map(shape -> Arguments.of(scope, ns, shape))));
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
    @ValueSource(strings = {LEGACY_NS, STABLE_NS})
    void validate_useMembershipWithReviewPolicyDuty_acceptedTerms_isAccepted(String ns) {
        var result = policyEngine.validate(shape("duty", ns, TERMS_IRI));

        assertThat(result.succeeded()).as(detail(result)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {LEGACY_NS, STABLE_NS})
    void validate_policyLevelObligation_reviewPolicy_acceptedTerms_isAccepted(String ns) {
        var result = policyEngine.validate(shape("obligation", ns, TERMS_IRI));

        assertThat(result.succeeded()).as(detail(result)).isTrue();
    }

    @Test
    void validate_acceptedTermsOnUsePermission_isAccepted() {
        var result = policyEngine.validate(shape("constraint", STABLE_NS, TERMS_IRI));

        assertThat(result.succeeded()).as(detail(result)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {TERMS_IRI, "http://example.org/terms", "https://example.org/terms", "urn:example:terms", "urn:eox:terms:tdac:v1"})
    void validate_acceptedTerms_absoluteIriVariants_areAccepted(String right) {
        var result = policyEngine.validate(dutyPolicy(STABLE_NS + ACCEPTED_TERMS, Operator.EQ, right));

        assertThat(result.succeeded()).as(detail(result)).isTrue();
    }

    @ParameterizedTest
    @EnumSource(value = Operator.class, names = {"NEQ", "IN", "IS_ANY_OF", "HAS_PART", "IS_NONE_OF"})
    void validate_acceptedTerms_nonEqOperator_isRejected(Operator operator) {
        var twin = policyEngine.validate(dutyPolicy(STABLE_NS + ACCEPTED_TERMS, Operator.EQ, TERMS_IRI));
        var result = policyEngine.validate(dutyPolicy(STABLE_NS + ACCEPTED_TERMS, operator, TERMS_IRI));

        assertThat(twin.succeeded()).as("EQ twin: " + detail(twin)).isTrue();
        assertThat(result.failed()).isTrue();
        assertThat(result.getFailureMessages()).anyMatch(m -> m.contains("operator")).noneMatch(m -> m.contains("not bound"));

        var onPermission = policyEngine.validate(permissionConstraintPolicy(STABLE_NS + ACCEPTED_TERMS, operator, TERMS_IRI));
        assertThat(onPermission.failed()).as("permission constraint").isTrue();
        assertThat(onPermission.getFailureMessages()).anyMatch(m -> m.contains("operator")).noneMatch(m -> m.contains("not bound"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"tdac-v1", "", "not an iri", "eox-policy:terms", "tdac:v1",
            "javascript://example.com/x", "ftp://host/x", "file://host/x", "data://a/b"})
    @NullSource
    void validate_acceptedTerms_nonIriRightOperand_isRejected(String right) {
        assertNonIriRejected(right);
    }

    @Test
    void validate_acceptedTerms_numberAndListRightOperand_isRejected() {
        assertNonIriRejected(42);
        assertNonIriRejected(List.of("https://a"));
    }

    @ParameterizedTest
    @MethodSource("boundTerms")
    void declaredTerms_boundToDeclaredScopeOnly(String iri) {
        assertThat(ruleBindingRegistry.isInScope(iri, DECLARED_SCOPE)).as("declared scope").isTrue();
        EVALUATED_SCOPES.forEach(scope -> assertThat(ruleBindingRegistry.isInScope(iri, scope)).as(scope).isFalse());
    }

    @ParameterizedTest
    @MethodSource("boundTerms")
    void declaredTerms_notInCatchAllOrFutureScope(String iri) {
        assertThat(ruleBindingRegistry.isInScope(iri, ALL_SCOPES)).as(ALL_SCOPES).isFalse();
        assertThat(ruleBindingRegistry.isInScope(iri, FUTURE_SCOPE)).as(FUTURE_SCOPE).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {LEGACY_NS, STABLE_NS})
    void evaluate_declaredTermsInFutureScope_dutyStaysOut(String ns) {
        // a new scope is covered by construction: declared terms are bound only to eox.profile.declared
        ruleBindingRegistry.bind(ODRL_USE_ACTION_ATTRIBUTE, FUTURE_SCOPE); // as if FUTURE_SCOPE joined RULE_SCOPES
        var policy = shape("duty", ns, TERMS_IRI);
        var filtered = new ScopeFilter(ruleBindingRegistry).applyScope(policy, FUTURE_SCOPE);
        assertThat(filtered.getPermissions()).singleElement().satisfies(p -> assertThat(p.getDuties()).isEmpty());
        var context = new PolicyContextImpl() {
            @Override
            public String scope() {
                return FUTURE_SCOPE;
            }
        };

        var result = policyEngine.evaluate(policy, context);

        assertThat(result.succeeded()).as(detail(result)).isTrue();
        assertThat(context.getProblems()).noneMatch(p -> p.contains("not evaluated"));
    }

    @ParameterizedTest
    @ValueSource(strings = {LEGACY_NS, STABLE_NS})
    void validate_acceptedTermsOnProhibition_isRejected(String ns) {
        var prohibition = Prohibition.Builder.newInstance().action(action(ODRL_USE_ACTION_ATTRIBUTE))
                .constraint(acceptedTerms(ns, Operator.EQ, TERMS_IRI)).build();
        var result = policyEngine.validate(Policy.Builder.newInstance().prohibition(prohibition).build());

        assertThat(result.failed()).isTrue();
        assertThat(result.getFailureMessages()).anyMatch(m -> m.contains("not bound to any functions")).noneMatch(m -> m.contains("not bound to any scopes"));
    }

    @Test
    void declaredTerms_onlyDeclaredTermsAreBound() {
        assertThat(ruleBindingRegistry.isInScope(REVIEW_POLICY, DECLARED_SCOPE)).as("reviewPolicy is declared").isTrue();
        assertThat(ruleBindingRegistry.isInScope("http://www.w3.org/ns/odrl/2/delete", DECLARED_SCOPE)).as("delete is declared (#1087)").isTrue();
        assertThat(ruleBindingRegistry.isInScope("http://www.w3.org/ns/odrl/2/elapsedTime", DECLARED_SCOPE)).as("elapsedTime is declared (#1087)").isTrue();
        assertThat(ruleBindingRegistry.isInScope("https://example.org/acceptedTerms", DECLARED_SCOPE)).isFalse();
        assertThat(ruleBindingRegistry.isInScope("http://www.w3.org/ns/odrl/2/annotate", DECLARED_SCOPE)).isFalse();
    }

    static Stream<String> boundTerms() {
        return Stream.of(REVIEW_POLICY, LEGACY_NS + ACCEPTED_TERMS, STABLE_NS + ACCEPTED_TERMS);
    }

    @Test
    void declaredScope_isRegistered() {
        assertThatNoException().isThrownBy(() -> policyEngine.createEvaluationPlan(DECLARED_SCOPE, shape("duty", STABLE_NS, TERMS_IRI)));
    }

    @ParameterizedTest(name = "{0} {1} {2}")
    @MethodSource("scopesAndShapes")
    void evaluate_storedPolicyWithDeclaredTerms_filteredOutOfEvaluatedScopes(String scope, String ns, String shape) {
        var policy = shape(shape, ns, TERMS_IRI);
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
        assertThat(detail(denied)).doesNotContain(ACCEPTED_TERMS).doesNotContain("reviewPolicy");
    }

    @ParameterizedTest
    @ValueSource(strings = {"permission", "obligation"})
    void evaluate_inDeclaredContext_isTripwire(String shape) throws Exception {
        var policy = "permission".equals(shape)
                ? Policy.Builder.newInstance().permission(Permission.Builder.newInstance()
                        .action(action(REVIEW_POLICY)).constraint(acceptedTerms(STABLE_NS, Operator.EQ, TERMS_IRI)).build()).build()
                : Policy.Builder.newInstance().duty(duty(STABLE_NS, Operator.EQ, TERMS_IRI)).build();
        var context = declaredContext();

        var result = policyEngine.evaluate(policy, context);

        assertThat(result.failed()).isTrue();
        assertThat(context.getProblems()).anyMatch(p -> p.contains("not evaluated"));
    }

    @ParameterizedTest
    @ValueSource(strings = {LEGACY_NS, STABLE_NS})
    void declaredOnlyPolicy_isStored_andFailsOpenForFullMembers_seeBacklog1065(String ns) {
        var policy = Policy.Builder.newInstance().permission(Permission.Builder.newInstance()
                .action(action(REVIEW_POLICY)).constraint(acceptedTerms(ns, Operator.EQ, TERMS_IRI)).build()).build();

        var stored = policyEngine.validate(policy);
        assertThat(stored.succeeded()).as("no guard, stored: " + detail(stored)).isTrue();

        for (var scope : List.of(NEGOTIATION_SCOPE, TRANSFER_SCOPE)) {
            assertThat(policyEngine.evaluate(policy, context(scope, fullMember())).succeeded()).as("FullMember in " + scope).isTrue();
            assertThat(policyEngine.evaluate(policy, context(scope, member("External"))).failed()).as("External in " + scope).isTrue();
            assertThat(policyEngine.evaluate(policy, context(scope, emptyMap())).failed()).as("no credential in " + scope).isTrue();
        }
        assertThat(policyEngine.evaluate(policy, context(CATALOG_SCOPE, member("External"))).succeeded()).as("catalog visible").isTrue();
    }

    /**
     * Second fail-open path, see backlog #1065: a permission whose action is reviewPolicy is dropped whole by every
     * evaluated scope, so the enforced constraint it carries is not enforced. Pinned so that a #1065 decision shows.
     */
    @Test
    void reviewPolicyPermissionWithEnforcedConstraint_isStored_andItsConstraintIsNotEnforced_seeBacklog1065() {
        var claim = atomic(STABLE_NS + "GenericClaim.$.MembershipCredential.membership.membershipType", Operator.EQ, "NeverMatches");
        var policy = Policy.Builder.newInstance().permission(Permission.Builder.newInstance()
                .action(action(REVIEW_POLICY)).constraint(claim).build()).build();

        var stored = policyEngine.validate(policy);
        assertThat(stored.succeeded()).as("stored: " + detail(stored)).isTrue();
        assertThat(policyEngine.evaluate(policy, context(NEGOTIATION_SCOPE, fullMember())).succeeded()).as("claim gate ignored").isTrue();
    }

    private void assertNonIriRejected(Object right) {
        var result = policyEngine.validate(dutyPolicy(STABLE_NS + ACCEPTED_TERMS, Operator.EQ, right));

        assertThat(result.failed()).isTrue();
        assertThat(result.getFailureMessages()).anyMatch(m -> m.contains("IRI")).noneMatch(m -> m.contains("not bound"));

        var onPermission = policyEngine.validate(permissionConstraintPolicy(STABLE_NS + ACCEPTED_TERMS, Operator.EQ, right));
        assertThat(onPermission.failed()).as("permission constraint").isTrue();
        assertThat(onPermission.getFailureMessages()).anyMatch(m -> m.contains("IRI")).noneMatch(m -> m.contains("not bound"));
    }

    private static Policy permissionConstraintPolicy(String leftOperand, Operator operator, Object right) {
        return Policy.Builder.newInstance().permission(Permission.Builder.newInstance().action(action(ODRL_USE_ACTION_ATTRIBUTE))
                .constraint(atomic(leftOperand, operator, right)).build()).build();
    }

    /**
     * Permission use + Membership EQ active, with acceptedTerms declared as a duty, a policy-level obligation or a
     * permission constraint.
     */
    private static Policy shape(String shape, String ns, Object right) {
        var permission = Permission.Builder.newInstance().action(action(ODRL_USE_ACTION_ATTRIBUTE));
        var membership = atomic(ns + MEMBERSHIP_CONSTRAINT, Operator.EQ, MembershipConstraintFunction.ACTIVE);
        var policy = Policy.Builder.newInstance();
        switch (shape) {
            case "duty" -> permission.constraint(membership).duty(duty(ns, Operator.EQ, right));
            case "obligation" -> {
                permission.constraint(membership);
                policy.duty(duty(ns, Operator.EQ, right));
            }
            case "constraint" -> permission.constraint(AndConstraint.Builder.newInstance()
                    .constraint(membership).constraint(acceptedTerms(ns, Operator.EQ, right)).build());
            default -> throw new IllegalArgumentException(shape);
        }
        return policy.permission(permission.build()).build();
    }

    private static Policy dutyPolicy(String leftOperand, Operator operator, Object right) {
        var permission = Permission.Builder.newInstance().action(action(ODRL_USE_ACTION_ATTRIBUTE))
                .duty(Duty.Builder.newInstance().action(action(REVIEW_POLICY)).constraint(atomic(leftOperand, operator, right)).build())
                .build();
        return Policy.Builder.newInstance().permission(permission).build();
    }

    private static Duty duty(String ns, Operator operator, Object right) {
        return Duty.Builder.newInstance().action(action(REVIEW_POLICY)).constraint(acceptedTerms(ns, operator, right)).build();
    }

    private static Constraint acceptedTerms(String ns, Operator operator, Object right) {
        return atomic(ns + ACCEPTED_TERMS, operator, right);
    }

    private static AtomicConstraint atomic(String leftOperand, Operator operator, Object right) {
        return AtomicConstraint.Builder.newInstance()
                .leftExpression(new LiteralExpression(leftOperand))
                .operator(operator)
                .rightExpression(new LiteralExpression(right))
                .build();
    }

    private static Action action(String type) {
        return Action.Builder.newInstance().type(type).build();
    }

    private static PolicyContext declaredContext() throws ReflectiveOperationException {
        return (PolicyContext) Class.forName(DECLARED_CONTEXT).getDeclaredConstructor().newInstance();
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
        return member("FullMember");
    }

    private static Map<String, Object> member(String membershipType) {
        var membership = VerifiableCredential.Builder.newInstance()
                .type(MEMBERSHIP_CREDENTIAL_TYPE)
                .issuer(new Issuer("did:web:issuer"))
                .issuanceDate(Instant.now())
                .credentialSubject(CredentialSubject.Builder.newInstance()
                        .claims(Map.of("membership", Map.of("membershipType", membershipType))).id("did:web:subject").build())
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
