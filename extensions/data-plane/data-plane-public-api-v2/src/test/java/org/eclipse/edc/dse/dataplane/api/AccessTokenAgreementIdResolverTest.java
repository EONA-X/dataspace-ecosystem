package org.eclipse.edc.dse.dataplane.api;

import org.eclipse.edc.connector.dataplane.spi.AccessTokenData;
import org.eclipse.edc.connector.dataplane.spi.iam.DataPlaneAccessTokenService;
import org.eclipse.edc.spi.iam.ClaimToken;
import org.eclipse.edc.spi.result.Result;
import org.eclipse.edc.spi.types.domain.DataAddress;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AccessTokenAgreementIdResolverTest {

    private final DataPlaneAccessTokenService accessTokenService = mock();
    private final AccessTokenAgreementIdResolver resolver = new AccessTokenAgreementIdResolver(accessTokenService);

    @Test
    void apply_returnsAgreementIdOfResolvedToken() {
        when(accessTokenService.resolve("jwt")).thenReturn(Result.success(tokenData(Map.of("agreement_id", "agreement-1"))));

        assertThat(resolver.apply("jwt")).contains("agreement-1");
    }

    @Test
    void apply_returnsEmpty_whenTokenCannotBeResolved() {
        when(accessTokenService.resolve("jwt")).thenReturn(Result.failure("token not found"));

        assertThat(resolver.apply("jwt")).isEmpty();
    }

    @Test
    void apply_returnsEmpty_whenAgreementIdIsMissing() {
        when(accessTokenService.resolve("jwt")).thenReturn(Result.success(tokenData(Map.of())));

        assertThat(resolver.apply("jwt")).isEmpty();
    }

    @Test
    void apply_returnsEmpty_whenAgreementIdIsNotString() {
        when(accessTokenService.resolve("jwt")).thenReturn(Result.success(tokenData(Map.of("agreement_id", 42))));

        assertThat(resolver.apply("jwt")).isEmpty();
    }

    private AccessTokenData tokenData(Map<String, Object> additionalProperties) {
        return new AccessTokenData("token-id", ClaimToken.Builder.newInstance().build(), DataAddress.Builder.newInstance().type("HttpData").build(), additionalProperties);
    }
}
