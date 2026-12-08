package org.eclipse.dse.edc.spi.telemetryagent;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

public class TelemetryRecordTypesTest {

    @Test
    public void from_returnsDataConsumption_whenStringIsNotInterned() {
        // new String(...) is deliberate: a non-interned instance catches reference comparison
        var type = new String("DataConsumption");

        assertThat(TelemetryRecordTypes.from(type)).isEqualTo(TelemetryRecordTypes.DATA_CONSUMPTION);
    }

    @Test
    public void from_returnsNull_whenTypeIsUnknown() {
        assertThat(TelemetryRecordTypes.from("unknown")).isNull();
    }

    @Test
    public void from_returnsNull_whenTypeIsNull() {
        assertThat(TelemetryRecordTypes.from(null)).isNull();
    }
}
