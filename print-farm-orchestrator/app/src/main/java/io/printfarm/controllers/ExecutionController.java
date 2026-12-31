package io.printfarm.controllers;

import io.printfarm.api.orders.ExecutionApi;
import io.printfarm.api.orders.model.Approval;
import io.printfarm.api.orders.model.AttemptView;
import io.printfarm.api.orders.model.Inspection;
import io.printfarm.mapper.ApiMapper;
import io.printfarm.service.ExecutionService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
public class ExecutionController implements ExecutionApi {

    private final ExecutionService execution;
    private final ApiMapper mapper;

    @Override
    public ResponseEntity<AttemptView> reserveAttempt(UUID id) {
        return ResponseEntity.ok(mapper.toView(execution.reserve(id)));
    }

    @Override
    public ResponseEntity<AttemptView> startAttempt(UUID id, Approval request) {
        return ResponseEntity.ok(mapper.toView(execution.start(id, request.getBedClear(), request.getMaterialChecked())));
    }

    @Override
    public ResponseEntity<AttemptView> reconcileAttempt(UUID id) {
        return ResponseEntity.ok(mapper.toView(execution.reconcile(id)));
    }

    @Override
    public ResponseEntity<AttemptView> inspectAttempt(UUID id, Inspection request) {
        return ResponseEntity.ok(mapper.toView(execution.inspect(id, request.getAccepted(), request.getUsedGrams(),
                request.getBedClear())));
    }

    @Override
    public ResponseEntity<AttemptView> releaseAttempt(UUID id) {
        return ResponseEntity.ok(mapper.toView(execution.release(id)));
    }
}
