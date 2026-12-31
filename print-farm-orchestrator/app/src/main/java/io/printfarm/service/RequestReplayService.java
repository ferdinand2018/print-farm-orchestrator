package io.printfarm.service;

public interface RequestReplayService {

    void replay(String system,
                String operation,
                String payload);
}
