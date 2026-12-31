package io.printfarm.clients;

import io.github.resilience4j.timelimiter.TimeLimiter;
import io.printfarm.api.catalog.model.Material;
import io.printfarm.api.printer.model.FileSelection;
import io.printfarm.api.printer.model.JobStatus;
import io.printfarm.config.PartnerProperties;
import io.printfarm.exception.ApplicationException;
import io.printfarm.exception.ValidationException;
import io.printfarm.model.PartnerRequest;
import io.printfarm.model.enums.ErrorCode;
import io.printfarm.service.RequestReplayService;
import io.printfarm.utils.JsonUtils;
import io.printfarm.utils.RequestValues;
import org.springframework.util.StringUtils;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeoutException;

import static io.printfarm.constants.PartnerConstants.ACTIVE_STATES;
import static io.printfarm.constants.PartnerConstants.CATALOG;
import static io.printfarm.constants.PartnerConstants.GCODE;
import static io.printfarm.constants.PartnerConstants.MATERIAL_FIELD;
import static io.printfarm.constants.PartnerConstants.MATERIAL_LOOKUP;
import static io.printfarm.constants.PartnerConstants.PRINTER;
import static io.printfarm.constants.PartnerConstants.PRINTER_ID;
import static io.printfarm.constants.PartnerConstants.PRINTER_ID_FIELD;
import static io.printfarm.constants.PartnerConstants.PRINTER_JOB;
import static io.printfarm.constants.PartnerConstants.PRINTER_START;

public class RemoteEquipment implements Equipment, RequestReplayService {

    private final PrinterFeignClient printer;
    private final CatalogFeignClient catalog;
    private final PartnerProperties.Printer config;
    private final PartnerCalls calls;
    private final TimeLimiter timeLimiter;
    private final Executor executor;

    public RemoteEquipment(PrinterFeignClient printer,
                           CatalogFeignClient catalog,
                           PartnerProperties properties,
                           PartnerCalls calls,
                           Executor executor) {
        this.printer = printer;
        this.catalog = catalog;
        this.config = properties.getPrinter();
        this.calls = calls;
        this.executor = executor;
        this.timeLimiter = TimeLimiter.of(config.getAvailabilityTimeout());
    }

    @Override
    public boolean available(String printerId, String material) {
        validatePrinter(printerId);
        var status = CompletableFuture.supplyAsync(() -> readJob(printerId), executor);
        var info = CompletableFuture.supplyAsync(() -> readMaterial(material), executor);
        var ready = status.thenCombine(info, (job, entry) -> job != null && "Operational".equals(job.getState())
                && entry != null && Boolean.TRUE.equals(entry.getEnabled()) && material.equalsIgnoreCase(entry.getCode()));
        return awaitAvailability(ready);
    }

    private boolean awaitAvailability(CompletableFuture<Boolean> ready) {
        try {
            return timeLimiter.executeFutureSupplier(() -> ready);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ApplicationException(ErrorCode.SERVICE_UNAVAILABLE, ex);
        } catch (Exception ex) {
            throw availabilityFailure(ex);
        }
    }

    private RuntimeException availabilityFailure(Throwable cause) {
        while ((cause instanceof ExecutionException || cause instanceof CompletionException) && cause.getCause() != null) {
            cause = cause.getCause();
        }
        return switch (cause) {
            case ApplicationException failure -> failure;
            case ValidationException failure -> failure;
            case TimeoutException timeout -> new ApplicationException(ErrorCode.EXTERNAL_SERVICE_TIMEOUT, timeout);
            default -> new ApplicationException(ErrorCode.EXTERNAL_SERVICE_ERROR, cause);
        };
    }

    private JobStatus readJob(String printerId) {
        var request = lookup(PRINTER, PRINTER_JOB, PRINTER_ID_FIELD, printerId);
        return calls.execute(request, () -> printer.getJob(printerId));
    }

    private Material readMaterial(String material) {
        var request = lookup(CATALOG, MATERIAL_LOOKUP, MATERIAL_FIELD, material);
        return calls.execute(request, () -> catalog.getMaterial(material));
    }

    private static PartnerRequest lookup(String system,
                                         String operation,
                                         String field,
                                         String value) {
        return new PartnerRequest(system, operation, JsonUtils.serialiseToJson(Map.of(field, value)),
                UUID.randomUUID().toString(), true, true);
    }

    @Override
    public void start(String printerId,
                      String fileName,
                      UUID attemptId) {
        validatePrinter(printerId);
        if (fileName == null || !GCODE.matcher(fileName).matches()) {
            throw new ValidationException("Expected a preloaded .gcode file in the printer root");
        }
        var selection = new FileSelection().command("select").print(true);
        var body = Map.of(PRINTER_ID_FIELD, printerId, "fileName", fileName, "selection", selection);
        var request = new PartnerRequest(PRINTER, PRINTER_START, JsonUtils.serialiseToJson(body),
                attemptId.toString(), config.isIdempotentStart(), false);
        calls.execute(request, () -> {
            printer.start(printerId, fileName, attemptId, selection);
            return null;
        });
    }

    @Override
    public String currentFile(String printerId) {
        validatePrinter(printerId);
        var status = readJob(printerId);
        if (status == null || status.getState() == null || !ACTIVE_STATES.contains(status.getState())
                || status.getJob() == null || status.getJob().getFile() == null) {
            return null;
        }
        return status.getJob().getFile().getName();
    }

    // Restored requests are routed by a fixed allowlist. Stored payloads cannot override host or authorization.
    @Override
    public void replay(String system,
                       String operation,
                       String payload) {
        var body = JsonUtils.parseJsonTree(payload);
        if (PRINTER.equals(system) && PRINTER_JOB.equals(operation)) {
            String printerId = RequestValues.stringValue(body, PRINTER_ID_FIELD, null);
            validatePrinter(printerId);
            calls.replay(lookup(system, operation, PRINTER_ID_FIELD, printerId), () -> printer.getJob(printerId));
        } else if (CATALOG.equals(system) && MATERIAL_LOOKUP.equals(operation)) {
            String code = RequestValues.stringValue(body, MATERIAL_FIELD, null);
            if (code == null || code.isBlank() || code.length() > 80) {
                throw new ValidationException("Invalid material in outbox");
            }
            calls.replay(lookup(system, operation, MATERIAL_FIELD, code), () -> catalog.getMaterial(code));
        } else {
            throw new ValidationException("Unknown request or manual reconciliation required");
        }
    }

    private void validatePrinter(String printerId) {
        if (printerId == null || !PRINTER_ID.matcher(printerId).matches()) {
            throw new ValidationException("Invalid printer identifier");
        }
        if (StringUtils.hasText(config.getSinglePrinterId()) && !printerId.equals(config.getSinglePrinterId())) {
            throw new ValidationException("Unknown printer in single-printer mode");
        }
    }
}
