package io.printfarm.controllers;

import io.printfarm.api.fleet.FleetApi;
import io.printfarm.api.fleet.model.AvailabilityRequest;
import io.printfarm.api.fleet.model.PrinterSpec;
import io.printfarm.api.fleet.model.ProfileSpec;
import io.printfarm.mapper.ApiMapper;
import io.printfarm.model.enums.FeatureToggles;
import io.printfarm.service.FeatureFlagsService;
import io.printfarm.service.FleetService;
import io.printfarm.service.PlanningService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class FleetController implements FleetApi {

    private final FleetService service;
    private final PlanningService planning;
    private final FeatureFlagsService flags;
    private final ApiMapper mapper;

    @Override
    public ResponseEntity<List<PrinterSpec>> listPrinters() {
        return ResponseEntity.ok(service.printers().stream().map(mapper::toSpec).toList());
    }

    @Override
    public ResponseEntity<PrinterSpec> registerPrinter(PrinterSpec request) {
        return ResponseEntity.status(201).body(mapper.toSpec(service.add(mapper.toPrinter(request))));
    }

    @Override
    public ResponseEntity<List<ProfileSpec>> listProfiles() {
        return ResponseEntity.ok(service.profiles().stream().map(mapper::toSpec).toList());
    }

    @Override
    public ResponseEntity<ProfileSpec> registerProfile(ProfileSpec request) {
        return ResponseEntity.status(201).body(mapper.toSpec(service.add(mapper.toProfile(request))));
    }

    @Override
    public ResponseEntity<PrinterSpec> setAvailability(String id, AvailabilityRequest request) {
        var printer = service.setAvailability(id, request.getOnline());
        if (!printer.isOnline() && flags.enabled(FeatureToggles.AUTO_REASSIGN)) {
            var preview = planning.preview();
            planning.confirm(preview.revision(), preview.anchor(), preview.algorithm());
        }
        return ResponseEntity.ok(mapper.toSpec(printer));
    }
}
