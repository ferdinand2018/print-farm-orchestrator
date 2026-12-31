package io.printfarm.model.enums;

import lombok.Getter;

@Getter
public enum FeatureToggles {

    SCHEDULING_V2("scheduling-v2", Boolean.FALSE),
    SHADOW_PLANNING("shadow-planning", Boolean.FALSE),
    AUTO_REASSIGN("auto-reassign", Boolean.FALSE),
    PAUSE_DISPATCH("pause-dispatch", Boolean.TRUE),
    TELEMETRY_BATCH_SIZE("telemetry-batch-size", 100);

    private final String key;
    private final Object defaultValue;

    FeatureToggles(String key, Object defaultValue) {
        this.key = key;
        this.defaultValue = defaultValue;
    }
}
