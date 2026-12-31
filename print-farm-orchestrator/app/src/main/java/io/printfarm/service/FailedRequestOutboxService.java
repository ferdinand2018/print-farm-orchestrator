package io.printfarm.service;

import io.printfarm.model.PartnerRequest;

public interface FailedRequestOutboxService {

    void save(PartnerRequest request,
              int status,
              int attempts,
              String errorCode);
}
