package org.eclipse.edc.spi.core;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.edc.spi.core.CoreConstants.readAllCredentialsScopes;

class CoreConstantsTest {

    /**
     * Exactly one scope, of type {@code VerifiableCredential}: several concrete scopes make every matching credential
     * mandatory for the holder, which rejected the authority (no DomainCredential) and emptied the federated catalog
     * (1bc6a6f, fixed by 57fdafe).
     */
    @ParameterizedTest
    @EnumSource(VcTypeScopeAlias.class)
    void readAllCredentialsScopes_isExactlyOneVerifiableCredentialReadScope(VcTypeScopeAlias alias) {
        assertThat(readAllCredentialsScopes(alias)).containsExactly(alias.value() + ":VerifiableCredential:read");
    }
}
