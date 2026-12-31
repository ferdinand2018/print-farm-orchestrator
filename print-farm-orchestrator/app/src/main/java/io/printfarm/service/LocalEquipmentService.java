package io.printfarm.service;

import io.printfarm.clients.Equipment;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
@ConditionalOnProperty(name = "app.partners.enabled", havingValue = "false")
public class LocalEquipmentService implements Equipment {

    private final Map<String, String> files = new ConcurrentHashMap<>();

    @Override
    public boolean available(String printerId, String material) {
        return true;
    }

    @Override
    public void start(String printerId,
                      String fileName,
                      UUID attemptId) {
        files.put(printerId, fileName);
    }

    @Override
    public String currentFile(String printerId) {
        return files.get(printerId);
    }
}
