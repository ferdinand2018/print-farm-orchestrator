package io.printfarm.utils;

import io.printfarm.exception.ApplicationException;
import io.printfarm.model.PlanInput;
import io.printfarm.model.enums.ErrorCode;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.zip.GZIPOutputStream;

@Component
public class SnapshotEncoder {

    public byte[] compress(PlanInput state) {
        try (var bytes = new ByteArrayOutputStream()) {
            try (var stream = new GZIPOutputStream(bytes)) {
                stream.write(JsonUtils.serialiseToJsonBytes(state));
            }
            return bytes.toByteArray();
        } catch (IOException e) {
            throw new ApplicationException(ErrorCode.INTERNAL_SERVER_ERROR, e);
        }
    }
}
