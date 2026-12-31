package io.printfarm.controllers;

import io.printfarm.api.orders.PlanningApi;
import io.printfarm.api.orders.model.AttemptView;
import io.printfarm.api.orders.model.ConfirmRequest;
import io.printfarm.api.orders.model.PlanView;
import io.printfarm.api.orders.model.Slot;
import io.printfarm.mapper.ApiMapper;
import io.printfarm.service.PlanRateLimitService;
import io.printfarm.service.PlanningService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class PlanningController implements PlanningApi {

    private final PlanningService service;
    private final PlanRateLimitService limit;
    private final ApiMapper mapper;

    @Override
    public ResponseEntity<PlanView> previewPlan() {
        limit.check();
        var plan = service.preview();
        var slots = plan.result().slots().stream().map(s -> new Slot()
                .orderId(s.orderId()).profileId(s.profile().getId()).printerId(s.printer().getId())
                .grams(s.profile().getGrams()).pieces(s.profile().getPieces()).lateMinutes(s.lateMinutes())
                .startAt(mapper.asDate(s.start())).endAt(mapper.asDate(s.end()))).toList();
        var warnings = plan.result().reasons().entrySet().stream()
                .map(e -> e.getKey() + " — " + e.getValue()).toList();
        return ResponseEntity.ok(new PlanView().revision(plan.revision()).anchor(mapper.asDate(plan.anchor()))
                .algorithm(plan.algorithm()).slots(slots).warnings(warnings));
    }

    @Override
    public ResponseEntity<List<AttemptView>> confirmPlan(ConfirmRequest request) {
        limit.check();
        var jobs = service.confirm(request.getRevision(), request.getAnchor().toInstant(), request.getAlgorithm());
        return ResponseEntity.ok(jobs.stream().map(mapper::toView).toList());
    }
}
