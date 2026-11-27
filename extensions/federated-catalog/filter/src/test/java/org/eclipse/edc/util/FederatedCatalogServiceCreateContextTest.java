package org.eclipse.edc.util;

import org.eclipse.edc.iam.verifiablecredentials.spi.model.CredentialSubject;
import org.eclipse.edc.iam.verifiablecredentials.spi.model.Issuer;
import org.eclipse.edc.iam.verifiablecredentials.spi.model.VerifiableCredential;
import org.eclipse.edc.spi.iam.ClaimToken;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.eclipse.dse.iam.policy.PolicyConstants.DOMAIN_CREDENTIAL_TYPE;
import static org.eclipse.dse.iam.policy.PolicyConstants.MEMBERSHIP_CREDENTIAL_TYPE;
import static org.eclipse.edc.FilterConstants.VC_CLAIMS;
import static org.eclipse.edc.spi.system.ServiceExtensionContext.ANONYMOUS_PARTICIPANT;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;

/**
 * Since EDC 0.16 {@code ParticipantAgent} refuses a null identity. {@code createContext} must give it one for every
 * caller, including one that presents no MembershipCredential: otherwise each filter request fails with a
 * NullPointerException.
 */
class FederatedCatalogServiceCreateContextTest {

    private static final String SUBJECT = "did:web:subject";
    private static final String OTHER_SUBJECT = "did:web:other";

    private final FederatedCatalogService service = new FederatedCatalogService(mock(), mock(), mock(), mock(), mock(), mock());

    @Test
    void withMembershipCredential_theAgentIdentityIsItsSubject() {
        var token = ClaimToken.Builder.newInstance()
                .claim(VC_CLAIMS, List.of(vc(DOMAIN_CREDENTIAL_TYPE, OTHER_SUBJECT), vc(MEMBERSHIP_CREDENTIAL_TYPE, SUBJECT)))
                .build();

        assertEquals(SUBJECT, service.createContext(token).participantAgent().getIdentity());
    }

    @Test
    void withoutMembershipCredential_theAgentIsAnonymous() {
        var token = ClaimToken.Builder.newInstance().claim(VC_CLAIMS, List.of(vc(DOMAIN_CREDENTIAL_TYPE, SUBJECT))).build();

        assertEquals(ANONYMOUS_PARTICIPANT, service.createContext(token).participantAgent().getIdentity());
    }

    @Test
    void withoutAnyCredential_theAgentIsAnonymous() {
        var token = ClaimToken.Builder.newInstance().build();

        assertEquals(ANONYMOUS_PARTICIPANT, service.createContext(token).participantAgent().getIdentity());
    }

    private static VerifiableCredential vc(String type, String subject) {
        return VerifiableCredential.Builder.newInstance()
                .type(type)
                .issuer(new Issuer("did:web:issuer"))
                .issuanceDate(Instant.now())
                .credentialSubject(CredentialSubject.Builder.newInstance().claims(Map.of("k", "v")).id(subject).build())
                .build();
    }
}
