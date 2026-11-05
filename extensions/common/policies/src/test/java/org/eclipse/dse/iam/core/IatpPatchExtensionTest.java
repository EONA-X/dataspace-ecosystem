package org.eclipse.dse.iam.core;

import org.eclipse.dse.spi.telemetry.RequestTelemetryPolicyContext;
import org.eclipse.edc.boot.system.injection.ObjectFactory;
import org.eclipse.edc.junit.extensions.DependencyInjectionExtension;
import org.eclipse.edc.policy.context.request.spi.RequestCatalogPolicyContext;
import org.eclipse.edc.policy.context.request.spi.RequestContractNegotiationPolicyContext;
import org.eclipse.edc.policy.context.request.spi.RequestPolicyContext;
import org.eclipse.edc.policy.context.request.spi.RequestTransferProcessPolicyContext;
import org.eclipse.edc.policy.engine.spi.PolicyEngine;
import org.eclipse.edc.policy.engine.spi.PolicyValidatorRule;
import org.eclipse.edc.spi.EdcException;
import org.eclipse.edc.spi.core.VcTypeScopeAlias;
import org.eclipse.edc.spi.iam.RequestScope;
import org.eclipse.edc.spi.system.ServiceExtensionContext;
import org.eclipse.edc.spi.system.configuration.ConfigFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.eclipse.edc.spi.core.CoreConstants.DSE_VC_TYPE_SCOPE_ALIAS_SETTING;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * {@link IatpPatchExtension} is where every DCP request built by a runtime gets its scope: the token scope granted on
 * the consumer side, the scope requested from the counterpart identity hub on the provider side.
 */
@ExtendWith(DependencyInjectionExtension.class)
class IatpPatchExtensionTest {

    private static final Set<Class<? extends RequestPolicyContext>> REQUEST_POLICY_CONTEXTS = Set.of(
            RequestCatalogPolicyContext.class,
            RequestContractNegotiationPolicyContext.class,
            RequestTransferProcessPolicyContext.class,
            RequestCatalogDiscoveryContext.class,
            RequestTelemetryPolicyContext.class);

    private final PolicyEngine policyEngine = mock();

    @BeforeEach
    void setUp(ServiceExtensionContext context) {
        context.registerService(PolicyEngine.class, policyEngine);
    }

    static Stream<Arguments> everyAliasOnEveryRequestPolicyContext() {
        return Arrays.stream(VcTypeScopeAlias.values())
                .flatMap(alias -> REQUEST_POLICY_CONTEXTS.stream().map(contextType -> Arguments.of(alias, contextType)));
    }

    @ParameterizedTest
    @MethodSource("everyAliasOnEveryRequestPolicyContext")
    void initialize_registersConfiguredAliasScopeOnRequestPolicyContext(VcTypeScopeAlias alias, Class<? extends RequestPolicyContext> contextType,
                                                                       ServiceExtensionContext context, ObjectFactory objectFactory) {
        when(context.getConfig()).thenReturn(ConfigFactory.fromMap(Map.of(DSE_VC_TYPE_SCOPE_ALIAS_SETTING, alias.value())));
        var extension = objectFactory.constructInstance(IatpPatchExtension.class);

        extension.initialize(context);

        assertThat(scopesAddedBy(contextType)).containsExactly(alias.value() + ":VerifiableCredential:read");
    }

    @Test
    void initialize_settingNotConfigured_registersLegacyAliasScope(ServiceExtensionContext context, ObjectFactory objectFactory) {
        when(context.getConfig()).thenReturn(ConfigFactory.empty());
        var extension = objectFactory.constructInstance(IatpPatchExtension.class);

        extension.initialize(context);

        REQUEST_POLICY_CONTEXTS.forEach(contextType ->
                assertThat(scopesAddedBy(contextType)).containsExactly(VcTypeScopeAlias.DSE.value() + ":VerifiableCredential:read"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "org.eclipse.dspace.dcp.vc.typ", "org.example.unknown.vc.type"})
    void initialize_invalidAlias_failsBoot(String invalidAlias, ServiceExtensionContext context, ObjectFactory objectFactory) {
        when(context.getConfig()).thenReturn(ConfigFactory.fromMap(Map.of(DSE_VC_TYPE_SCOPE_ALIAS_SETTING, invalidAlias)));
        var extension = objectFactory.constructInstance(IatpPatchExtension.class);

        assertThatThrownBy(() -> extension.initialize(context))
                .isInstanceOf(EdcException.class)
                .hasMessageContaining(DSE_VC_TYPE_SCOPE_ALIAS_SETTING);
        verifyNoInteractions(policyEngine);
    }

    /**
     * Runs the post-validator registered for the given context type against a fresh request scope and returns the
     * scopes it added.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private Set<String> scopesAddedBy(Class<? extends RequestPolicyContext> contextType) {
        ArgumentCaptor<PolicyValidatorRule> captor = ArgumentCaptor.forClass(PolicyValidatorRule.class);
        verify(policyEngine).registerPostValidator(eq((Class) contextType), captor.capture());
        var requestScopeBuilder = RequestScope.Builder.newInstance();

        captor.getValue().apply(null, new DefaultScopeExtractorTest.TestPolicyContext(requestScopeBuilder));

        return requestScopeBuilder.build().getScopes();
    }
}
