package io.printfarm.service;

import io.printfarm.model.enums.FeatureToggles;

import java.util.Optional;

@FunctionalInterface
public interface ToggleSourceService {

    Optional<Object> read(FeatureToggles flag);
}
