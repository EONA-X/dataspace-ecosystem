package org.eclipse.edc.spi.core;

import org.eclipse.edc.spi.EdcException;

import java.util.Arrays;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * The VC-type scope aliases (the first token of a DCP scope {@code <alias>:<CredentialType>:<operation>}) EONA-X knows.
 * The identity hub accepts every one of them; a runtime emits the single one selected by
 * {@link CoreConstants#DSE_VC_TYPE_SCOPE_ALIAS_SETTING} (eona-x/backlog#1037).
 */
public enum VcTypeScopeAlias {

    /**
     * Legacy EONA-X alias, emitted when {@link CoreConstants#DSE_VC_TYPE_SCOPE_ALIAS_SETTING} is not set.
     */
    DSE("org.eclipse.dse.vc.type"),

    /**
     * DCP 1.0 spec's standard alias, also used by mds-edc 2.6.2 and IdentityHub 0.18's default ({@code DcpExtension}).
     */
    DCP("org.eclipse.dspace.dcp.vc.type"),

    /**
     * Upstream IdentityHub 0.15's default alias.
     */
    EDC("org.eclipse.edc.vc.type");

    private final String value;

    VcTypeScopeAlias(String value) {
        this.value = value;
    }

    /**
     * The alias as written in a scope string.
     */
    public String value() {
        return value;
    }

    /**
     * Finds the alias written in a scope string, ignoring case.
     */
    public static Optional<VcTypeScopeAlias> find(String value) {
        return Arrays.stream(values())
                .filter(alias -> alias.value.equalsIgnoreCase(value))
                .findFirst();
    }

    /**
     * Every alias value, comma-separated, for error messages.
     */
    public static String allValues() {
        return Arrays.stream(values()).map(VcTypeScopeAlias::value).collect(Collectors.joining(", "));
    }

    /**
     * Resolves the value of {@link CoreConstants#DSE_VC_TYPE_SCOPE_ALIAS_SETTING}, ignoring case and surrounding
     * whitespace. {@code null} (setting not configured) resolves to {@link #DSE}.
     *
     * @throws EdcException if the value is not a known alias. An unknown alias would make the counterpart identity
     *                      hub reject every presentation query, so it must fail the runtime at startup instead.
     */
    public static VcTypeScopeAlias fromSetting(String value) {
        if (value == null) {
            return DSE;
        }
        return find(value.trim())
                .orElseThrow(() -> new EdcException("Invalid value '%s' for setting '%s', expected one of: %s".formatted(
                        value, CoreConstants.DSE_VC_TYPE_SCOPE_ALIAS_SETTING, allValues())));
    }
}
