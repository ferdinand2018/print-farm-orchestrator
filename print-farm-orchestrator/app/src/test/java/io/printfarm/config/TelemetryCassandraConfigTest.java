package io.printfarm.config;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TelemetryCassandraConfigTest {

    @Test
    void loadsBothVersionedScriptsFromResourcesAndSkipsInstalledVersions() {
        var scripts = TelemetryCassandraConfig.migrationRepository();
        assertThat(scripts.getLatestVersion()).isGreaterThanOrEqualTo(2);
        assertThat(scripts.getMigrationsSinceVersion(0)).hasSizeGreaterThanOrEqualTo(2);
        assertThat(scripts.getMigrationsSinceVersion(scripts.getLatestVersion())).isEmpty();
    }
}
