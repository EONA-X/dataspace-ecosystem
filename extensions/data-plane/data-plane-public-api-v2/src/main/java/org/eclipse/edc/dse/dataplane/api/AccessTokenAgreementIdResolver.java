package org.eclipse.edc.dse.dataplane.api;

import org.eclipse.edc.connector.dataplane.spi.iam.DataPlaneAccessTokenService;

import java.util.Optional;
import java.util.function.Function;

/**
 * Resolves the agreement id of a provider-issued access token: the token is decoded and the
 * {@code agreement_id} entry of its additional properties is returned. Empty when the token
 * cannot be resolved or carries no String {@code agreement_id}.
 */
public class AccessTokenAgreementIdResolver implements Function<String, Optional<String>> {

    static final String AGREEMENT_ID_KEY = "agreement_id";

    private final DataPlaneAccessTokenService accessTokenService;

    public AccessTokenAgreementIdResolver(DataPlaneAccessTokenService accessTokenService) {
        this.accessTokenService = accessTokenService;
    }

    @Override
    public Optional<String> apply(String token) {
        var result = accessTokenService.resolve(token);
        if (result.failed()) {
            return Optional.empty();
        }
        return Optional.ofNullable(result.getContent().additionalProperties().get(AGREEMENT_ID_KEY))
                .filter(String.class::isInstance)
                .map(String.class::cast);
    }
}
