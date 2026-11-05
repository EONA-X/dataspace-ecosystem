package org.eclipse.dse.iam.policy;

import org.eclipse.edc.policy.engine.spi.PolicyContextImpl;
import org.eclipse.edc.policy.engine.spi.PolicyScope;

/**
 * Context of the declared scope: the scope the declared terms (see {@link PolicyConstants#REVIEW_POLICY_ACTION},
 * {@link PolicyConstants#ACCEPTED_TERMS_CONSTRAINT}, {@link PolicyConstants#DELETE_ACTION},
 * {@link PolicyConstants#ELAPSED_TIME_CONSTRAINT}) are bound to so that policy validation accepts them. No component
 * evaluates this scope, so such terms are stored and carried but never enforced.
 */
public class DeclaredTermsPolicyContext extends PolicyContextImpl {

    @PolicyScope
    public static final String DECLARED_SCOPE = "eox.profile.declared";

    @Override
    public String scope() {
        return DECLARED_SCOPE;
    }
}
