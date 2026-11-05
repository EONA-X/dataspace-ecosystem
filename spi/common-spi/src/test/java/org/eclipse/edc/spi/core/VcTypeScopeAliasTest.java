package org.eclipse.edc.spi.core;

import org.eclipse.edc.spi.EdcException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.eclipse.edc.spi.core.CoreConstants.DSE_VC_TYPE_SCOPE_ALIAS_SETTING;

class VcTypeScopeAliasTest {

    @ParameterizedTest
    @EnumSource(VcTypeScopeAlias.class)
    void fromSetting_resolvesEveryAlias(VcTypeScopeAlias alias) {
        assertThat(VcTypeScopeAlias.fromSetting(alias.value())).isEqualTo(alias);
    }

    @ParameterizedTest
    @EnumSource(VcTypeScopeAlias.class)
    void fromSetting_ignoresCaseAndSurroundingWhitespace(VcTypeScopeAlias alias) {
        assertThat(VcTypeScopeAlias.fromSetting("  " + alias.value().toUpperCase() + " ")).isEqualTo(alias);
    }

    @Test
    void fromSetting_notConfigured_resolvesToLegacyAlias() {
        assertThat(VcTypeScopeAlias.fromSetting(null)).isEqualTo(VcTypeScopeAlias.DSE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "org.eclipse.dspace.dcp.vc.typ", "org.example.unknown.vc.type"})
    void fromSetting_rejectsUnknownValue(String value) {
        assertThatThrownBy(() -> VcTypeScopeAlias.fromSetting(value))
                .isInstanceOf(EdcException.class)
                .hasMessageContaining(DSE_VC_TYPE_SCOPE_ALIAS_SETTING)
                .hasMessageContaining(VcTypeScopeAlias.DSE.value())
                .hasMessageContaining(VcTypeScopeAlias.DCP.value())
                .hasMessageContaining(VcTypeScopeAlias.EDC.value());
    }

    @Test
    void values() {
        assertThat(VcTypeScopeAlias.DSE.value()).isEqualTo("org.eclipse.dse.vc.type");
        assertThat(VcTypeScopeAlias.DCP.value()).isEqualTo("org.eclipse.dspace.dcp.vc.type");
        assertThat(VcTypeScopeAlias.EDC.value()).isEqualTo("org.eclipse.edc.vc.type");
    }
}
