package io.printfarm.model;

import java.time.Instant;
import java.util.List;

public record PlanInput(long revision,
                        Instant anchor,
                        List<Printer> printers,
                        List<PrintProfile> profiles,
                        List<PrintOrder> orders,
                        List<Attempt> fixed) {
}
