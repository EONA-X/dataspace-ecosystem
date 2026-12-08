package org.eclipse.dse.iam.policy;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CredentialsUtilsTest {

    @Test
    void parseListEncodedClaim_parsesBracedListWithMixedQuotes() {
        List<String> result = CredentialsUtils.parseListEncodedClaim("{a,'b',\"c\"}");

        assertThat(result).containsExactly("a", "b", "c");
    }

    @Test
    void parseListEncodedClaim_parsesBracketedList() {
        List<String> result = CredentialsUtils.parseListEncodedClaim("[\"x\"]");

        assertThat(result).containsExactly("x");
    }

    @Test
    void parseListEncodedClaim_returnsNull_whenScalar() {
        assertThat(CredentialsUtils.parseListEncodedClaim("x")).isNull();
    }
}
