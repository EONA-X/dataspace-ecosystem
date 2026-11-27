package org.eclipse.dse.identityhub;

import org.eclipse.edc.spi.core.VcTypeScopeAlias;
import org.eclipse.edc.spi.query.Criterion;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import static java.lang.String.join;
import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.dse.identityhub.DseScopeToCriterionTransformer.CONTAINS_OPERATOR;
import static org.eclipse.dse.identityhub.DseScopeToCriterionTransformer.SCOPE_SEPARATOR;
import static org.eclipse.dse.identityhub.DseScopeToCriterionTransformer.TYPE_OPERAND;
import static org.eclipse.edc.spi.core.CoreConstants.readAllCredentialsScopes;

class DseScopeToCriterionTransformerTest {

    private static final String CREDENTIAL_TYPE = UUID.randomUUID().toString();
    private final DseScopeToCriterionTransformer transformer = new DseScopeToCriterionTransformer();

    /**
     * #1037: the EONA-X identity hub must answer a presentation query built with its own alias (EONA-X to EONA-X
     * negotiation), the DCP 1.0 standard alias (mds-edc 2.6.2, IdentityHub 0.18 default) or IdentityHub 0.15's
     * default alias.
     */
    @ParameterizedTest
    @EnumSource(VcTypeScopeAlias.class)
    void transform_acceptsEveryKnownVcTypeScopeAlias(VcTypeScopeAlias alias) {
        var scope = join(SCOPE_SEPARATOR, alias.value(), CREDENTIAL_TYPE, "read");

        var result = transformer.transformScope(scope);

        assertThat(result.succeeded()).isTrue();
        assertThat(result.getContent()).usingRecursiveComparison().isEqualTo(List.of(new Criterion(TYPE_OPERAND, CONTAINS_OPERATOR, CREDENTIAL_TYPE)));
    }

    @ParameterizedTest
    @EnumSource(VcTypeScopeAlias.class)
    void transform_acceptsKnownAliasRegardlessOfCase(VcTypeScopeAlias alias) {
        var scope = join(SCOPE_SEPARATOR, alias.value().toUpperCase(), CREDENTIAL_TYPE, "read");

        var result = transformer.transformScope(scope);

        assertThat(result.succeeded()).isTrue();
        assertThat(result.getContent()).usingRecursiveComparison().isEqualTo(List.of(new Criterion(TYPE_OPERAND, CONTAINS_OPERATOR, CREDENTIAL_TYPE)));
    }

    static Stream<Arguments> everyAliasWithEveryOperation() {
        return Arrays.stream(VcTypeScopeAlias.values())
                .flatMap(alias -> Stream.of("read", "*", "all").map(operation -> Arguments.of(alias, operation)));
    }

    @ParameterizedTest
    @MethodSource("everyAliasWithEveryOperation")
    void transform_acceptsEverySupportedOperationOnEveryAlias(VcTypeScopeAlias alias, String operation) {
        var scope = join(SCOPE_SEPARATOR, alias.value(), CREDENTIAL_TYPE, operation);

        var result = transformer.transformScope(scope);

        assertThat(result.succeeded()).isTrue();
        assertThat(result.getContent()).usingRecursiveComparison().isEqualTo(List.of(new Criterion(TYPE_OPERAND, CONTAINS_OPERATOR, CREDENTIAL_TYPE)));
    }

    /**
     * Emitter/receiver contract: every scope a runtime can emit ({@code CoreConstants.readAllCredentialsScopes}, in
     * common-spi) must be accepted by the identity hub (this module). The two sides live in separate modules, so an
     * alias added on one side only would otherwise go unnoticed.
     */
    @ParameterizedTest
    @EnumSource(VcTypeScopeAlias.class)
    void transform_acceptsEveryEmittableReadAllCredentialsScope(VcTypeScopeAlias alias) {
        var scopes = readAllCredentialsScopes(alias);

        assertThat(scopes).isNotEmpty().allSatisfy(scope -> {
            var result = transformer.transformScope(scope);

            assertThat(result.succeeded()).isTrue();
            assertThat(result.getContent()).usingRecursiveComparison().isEqualTo(List.of(new Criterion(TYPE_OPERAND, CONTAINS_OPERATOR, "VerifiableCredential")));
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"org.example.unknown.vc.type", "org.eclipse.dspace.dcp.vc.type.suffix", ""})
    void transform_rejectsUnsupportedAlias(String unknownAlias) {
        var scope = join(SCOPE_SEPARATOR, unknownAlias, CREDENTIAL_TYPE, "read");

        var result = transformer.transformScope(scope);

        assertThat(result.failed()).isTrue();
        assertThat(result.getFailureDetail())
                .contains(VcTypeScopeAlias.DSE.value())
                .contains(VcTypeScopeAlias.DCP.value())
                .contains(VcTypeScopeAlias.EDC.value())
                .contains(unknownAlias);
    }

    @Test
    void transform_nullScope_fails() {
        var result = transformer.transformScope(null);

        assertThat(result.failed()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"org.eclipse.dse.vc.type:VerifiableCredential", "org.eclipse.dse.vc.type:VerifiableCredential:read:extra", ""})
    void transform_wrongTokenCount_fails(String malformedScope) {
        var result = transformer.transformScope(malformedScope);

        assertThat(result.failed()).isTrue();
        assertThat(result.getFailureDetail()).isEqualTo("Scope string cannot be converted: Scope string has invalid format.");
    }

    @Test
    void transform_unsupportedOperation_fails() {
        var scope = join(SCOPE_SEPARATOR, VcTypeScopeAlias.DSE.value(), CREDENTIAL_TYPE, "write");

        var result = transformer.transformScope(scope);

        assertThat(result.failed()).isTrue();
        assertThat(result.getFailureDetail()).isEqualTo("Scope string cannot be converted: Invalid scope operation: write");
    }

}
