package org.eclipse.edc.util;

import org.eclipse.edc.policy.model.Action;
import org.eclipse.edc.policy.model.Permission;
import org.eclipse.edc.policy.model.Policy;
import org.eclipse.edc.spi.core.VcTypeScopeAlias;
import org.eclipse.edc.spi.iam.ClaimToken;
import org.eclipse.edc.spi.iam.IdentityService;
import org.eclipse.edc.spi.iam.TokenRepresentation;
import org.eclipse.edc.spi.iam.VerificationContext;
import org.eclipse.edc.spi.monitor.Monitor;
import org.eclipse.edc.spi.result.Result;

import java.util.Set;

import static org.eclipse.edc.spi.core.CoreConstants.readAllCredentialsScopes;

public class IdentityServiceValidator {

    private final IdentityService identityService;

    private final Monitor monitor;

    private final String participantId;

    private final Set<String> readAllCredentialScopes;

    private static final String DISCOVERABILITY_USE_ACTION = "discoverability:use";

    public IdentityServiceValidator(IdentityService identityService, Monitor monitor, String participantId, VcTypeScopeAlias scopeAlias) {
        this.identityService = identityService;
        this.monitor = monitor;
        this.participantId = participantId;
        this.readAllCredentialScopes = readAllCredentialsScopes(scopeAlias);
    }

    public ClaimToken validate(TokenRepresentation uncheckedToken) {
        Result<ClaimToken> validClaims = identityService.verifyJwtToken(participantId, uncheckedToken, createContext(readAllCredentialScopes));
        if (validClaims.failed()) {
            monitor.warning("Token validation failed " + validClaims.getFailureMessages());
        }
        return validClaims.getContent();
    }

    private VerificationContext createContext(Set<String> scopes) {
        return VerificationContext.Builder.newInstance()
                .policy(Policy.Builder.newInstance()
                        .permission(Permission.Builder.newInstance()
                                .action(Action.Builder.newInstance()
                                        .type(DISCOVERABILITY_USE_ACTION).build()).build()).build())
                .scopes(scopes)
                .build();
    }
}
