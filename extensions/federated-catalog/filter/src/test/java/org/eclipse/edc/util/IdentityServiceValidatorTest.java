package org.eclipse.edc.util;

import org.eclipse.edc.spi.core.VcTypeScopeAlias;
import org.eclipse.edc.spi.iam.ClaimToken;
import org.eclipse.edc.spi.iam.IdentityService;
import org.eclipse.edc.spi.iam.TokenRepresentation;
import org.eclipse.edc.spi.iam.VerificationContext;
import org.eclipse.edc.spi.monitor.Monitor;
import org.eclipse.edc.spi.result.Result;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link IdentityServiceValidator} is where the authority catalog filter requests the participant's VCs: the scopes
 * of the {@link VerificationContext} are the ones requested from the participant's identity hub.
 */
class IdentityServiceValidatorTest {

    private static final String PARTICIPANT_ID = "did:web:authority";

    private final IdentityService identityService = mock();
    private final Monitor monitor = mock();
    private final TokenRepresentation token = TokenRepresentation.Builder.newInstance().token("token").build();

    @ParameterizedTest
    @EnumSource(VcTypeScopeAlias.class)
    void validate_requestsReadAllCredentialsScopeWithConfiguredAlias(VcTypeScopeAlias alias) {
        var claims = ClaimToken.Builder.newInstance().build();
        var captor = ArgumentCaptor.forClass(VerificationContext.class);
        when(identityService.verifyJwtToken(eq(PARTICIPANT_ID), eq(token), captor.capture())).thenReturn(Result.success(claims));

        var result = new IdentityServiceValidator(identityService, monitor, PARTICIPANT_ID, alias).validate(token);

        assertThat(result).isSameAs(claims);
        assertThat(captor.getValue().getScopes()).containsExactly(alias.value() + ":VerifiableCredential:read");
    }

    @Test
    void validate_verificationFails_returnsNull() {
        when(identityService.verifyJwtToken(eq(PARTICIPANT_ID), eq(token), any())).thenReturn(Result.failure("invalid token"));

        var result = new IdentityServiceValidator(identityService, monitor, PARTICIPANT_ID, VcTypeScopeAlias.DCP).validate(token);

        assertThat(result).isNull();
        verify(monitor).warning(any(String.class));
    }
}
