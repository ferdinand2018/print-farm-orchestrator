package io.printfarm.clients;

import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import io.printfarm.exception.ApplicationException;
import io.printfarm.exception.ValidationException;
import io.printfarm.model.PartnerRequest;
import io.printfarm.model.enums.ErrorCode;
import io.printfarm.model.soap.warehouse.ReservationRequest;
import io.printfarm.model.soap.warehouse.ReservationResponse;
import io.printfarm.utils.XmlUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ws.client.WebServiceIOException;
import org.springframework.ws.client.WebServiceTransportException;
import org.springframework.ws.client.core.WebServiceTemplate;
import org.springframework.ws.soap.client.core.SoapActionCallback;

import java.util.Objects;
import java.util.UUID;

import static io.printfarm.constants.LogFields.OPERATION;
import static io.printfarm.constants.MetricNames.WAREHOUSE_REQUEST;
import static io.printfarm.constants.PartnerConstants.RELEASE;
import static io.printfarm.constants.PartnerConstants.RESERVATION_ACTION;
import static io.printfarm.constants.PartnerConstants.RESERVE;
import static io.printfarm.constants.PartnerConstants.SETTLE;
import static io.printfarm.constants.PartnerConstants.STATUS;
import static io.printfarm.constants.PartnerConstants.WAREHOUSE;

@Slf4j
@RequiredArgsConstructor
public class WarehouseSoapClient implements Warehouse {

    private final WebServiceTemplate template;
    private final PartnerCalls calls;
    private final ObservationRegistry observations;

    @Override
    public boolean reserve(UUID attemptId,
                           String spoolId,
                           int grams) {
        if (grams <= 0 || spoolId == null || spoolId.isBlank()) {
            throw new ValidationException("A reservation requires a spool and a positive weight");
        }
        var response = write(new ReservationRequest(RESERVE, attemptId.toString(), spoolId, grams));
        if ("DECLINED".equals(response.getState())) {
            return false;
        }
        if (!"RESERVED".equals(response.getState()) || !spoolId.equals(response.getSpoolId())
                || !Objects.equals(grams, response.getReservedGrams())) {
            throw new ApplicationException(ErrorCode.INVALID_PARTNER_RESPONSE);
        }
        return true;
    }

    @Override
    public void settle(UUID attemptId, int usedGrams) {
        if (usedGrams < 0) {
            throw new ValidationException("Used weight must be non-negative");
        }
        var operation = usedGrams == 0 ? RELEASE : SETTLE;
        var expected = usedGrams == 0 ? "RELEASED" : "SETTLED";
        var response = write(new ReservationRequest(operation, attemptId.toString(), null, usedGrams));
        if (!expected.equals(response.getState()) || !Objects.equals(usedGrams, response.getUsedGrams())) {
            throw new ApplicationException(ErrorCode.INVALID_PARTNER_RESPONSE);
        }
    }

    private ReservationResponse write(ReservationRequest request) {
        // The warehouse deduplicates changes by (attemptId, operation), even after a lost response.
        var call = new PartnerRequest(WAREHOUSE, request.getOperation(), XmlUtils.serialiseToXml(request),
                request.getAttemptId(), true, false);
        return calls.execute(call, () -> exchangeWithReconciliation(request));
    }

    private ReservationResponse exchangeWithReconciliation(ReservationRequest request) {
        try {
            return exchange(request);
        } catch (WebServiceTransportException rejected) {
            throw rejected;
        } catch (WebServiceIOException uncertain) {
            return reconcile(request, uncertain);
        }
    }

    private ReservationResponse reconcile(ReservationRequest request, WebServiceIOException uncertain) {
        log.warn("Checking warehouse after missing {} response, attemptId={}",
                request.getOperation(), request.getAttemptId());
        var check = new ReservationRequest(STATUS, request.getAttemptId(), null, null);
        var state = exchange(check);
        if ("UNKNOWN".equals(state.getState()) || ("RESERVED".equals(state.getState())
                && !RESERVE.equals(request.getOperation()))) {
            throw uncertain;
        }
        return state;
    }

    private ReservationResponse exchange(ReservationRequest request) {
        var result = Observation.createNotStarted(WAREHOUSE_REQUEST, observations)
                .lowCardinalityKeyValue(OPERATION, request.getOperation())
                .observe(() -> template.marshalSendAndReceive(request, new SoapActionCallback(RESERVATION_ACTION)));
        if (result == null) {
            throw new WebServiceIOException("Empty warehouse response");
        }
        if (!(result instanceof ReservationResponse response) || !request.getAttemptId().equals(response.getAttemptId())) {
            throw new ApplicationException(ErrorCode.INVALID_PARTNER_RESPONSE);
        }
        return response;
    }
}
