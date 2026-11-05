package org.eclipse.edc.spi.core;

import java.util.List;
import java.util.Set;

public interface CoreConstants {
    String DSE_NS = "https://w3id.org/eonax/v0.0.1/ns/";
    String DSE_POLICY_PREFIX = "eox-policy";

    /**
     * Stable namespace of the Eona-X ODRL profile, the one the {@value #DSE_POLICY_PREFIX} JSON-LD prefix expands to
     * (EONA-X/eona-vocabularies-reference#13). Profile releases are identified by their {@code owl:versionIRI}
     * ({@code https://eona-x.eu/vocabulary/odrl-profile/v0.0.N#}), never by this namespace, so a policy written against
     * it keeps its meaning across profile releases.
     */
    String DSE_POLICY_PROFILE_NS = "https://eona-x.eu/vocabulary/odrl-profile#";

    /**
     * Legacy namespace of the eox-policy left operands. Still accepted, with the same functions and semantics as
     * {@link #DSE_POLICY_PROFILE_NS}, because stored policy definitions and live contract agreements carry it.
     * Stored policies are migrated by eona-x/backlog#995; support is dropped by eona-x/backlog#996.
     */
    String DSE_POLICY_NS = "https://w3id.org/eonax/policy/";

    /**
     * Every namespace accepted for eox-policy left operands, stable first.
     */
    List<String> DSE_POLICY_NAMESPACES = List.of(DSE_POLICY_PROFILE_NS, DSE_POLICY_NS);

    /**
     * Setting key selecting the VC-type scope alias put in the presentation-query scopes this runtime builds
     * ({@code IatpPatchExtension}, {@code CatalogFilteringController}, {@code IdentityServiceValidator}).
     * Defaults to the legacy {@link VcTypeScopeAlias#DSE}. Switch it to {@link VcTypeScopeAlias#DCP} only once
     * every EONA-X identity hub accepts that alias (eona-x/backlog#1037 MR 1), otherwise EONA-X participants stop
     * understanding each other. Exactly one alias is emitted: an identity hub rejects the whole query if any scope
     * has an alias it does not know. The value must be one of {@link VcTypeScopeAlias}; any other value fails the
     * runtime at startup ({@link VcTypeScopeAlias#fromSetting(String)}).
     */
    String DSE_VC_TYPE_SCOPE_ALIAS_SETTING = "dse.dcp.scope.alias";

    /**
     * The single scope granting or requesting read access to every VC of the holder (every VC carries the
     * {@code VerifiableCredential} type), written with the given VC-type scope alias.
     * <p>
     * Must stay exactly one {@code VerifiableCredential} scope: DcpIdentityService requires each requested concrete
     * scope to be matched by a presented credential, so adding e.g. a DomainCredential scope makes that credential
     * mandatory and rejects holders without it, such as the authority (1bc6a6f, fixed by 57fdafe). Locked by
     * {@code CoreConstantsTest}.
     */
    static Set<String> readAllCredentialsScopes(VcTypeScopeAlias scopeAlias) {
        return Set.of("%s:VerifiableCredential:read".formatted(scopeAlias.value()));
    }
}
