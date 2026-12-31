package io.printfarm.service;

import io.printfarm.model.PlanInput;
import io.printfarm.model.PrintOrder;
import io.printfarm.model.PrintProfile;
import io.printfarm.model.Printer;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class PlannerServiceTest {

    private final PlannerService planner = new PlannerService();
    private final Instant start = Instant.parse("2031-01-01T09:00:00Z");

    @Test
    void fourBatchesFinishAt1220AndOnlyTwoMoveWhenPrinterFails() {
        var order = PrintOrder.builder().id(UUID.randomUUID()).model("bracket").material("PLA").color("black")
                .createdAt(start).dueAt(start.plusSeconds(4 * 3600)).quantity(48).build();
        var p1 = printer("P1");
        var p2 = printer("P2");
        var profiles = List.of(profile(12), profile(2));
        var original = planner.calculate(new PlanInput(1, start, List.of(p2, p1), profiles,
                List.of(order), List.of()), false);
        assertThat(original.slots()).hasSize(4);
        assertThat(original.slots().getLast().end()).isEqualTo("2031-01-01T12:20:00Z");
        assertThat(original.delay()).isZero();
        order.setAccepted(24);
        p2.setOnline(false);
        var afterFailure = planner.calculate(new PlanInput(2, start.plusSeconds(6000), List.of(p2, p1),
                profiles, List.of(order), List.of()), false);
        assertThat(afterFailure.slots()).hasSize(2).allMatch(slot -> slot.printer() == p1);
        assertThat(afterFailure.slots().getLast().end()).isEqualTo("2031-01-01T14:00:00Z");
        assertThat(afterFailure.delay()).isEqualTo(60);
    }

    @Test
    void exactSplitAvoidsGreedyDeadEndAndRejectsOverproduction() {
        var candidates = List.of(profile(6), profile(4));
        assertThat(planner.split(8, candidates)).extracting(PrintProfile::getPieces).containsExactly(4, 4);
        assertThat(planner.split(7, candidates)).isEmpty();
    }

    @Test
    void rejectsOversizedParts() {
        var order = PrintOrder.builder().id(UUID.randomUUID()).model("bracket").material("PLA")
                .quantity(12).color("black").createdAt(start).dueAt(start).build();
        var file = profile(12);
        file.setWidthMm(250);
        var result = planner.calculate(new PlanInput(1, start, List.of(printer("A")), List.of(file),
                List.of(order), List.of()), false);
        assertThat(result.slots()).isEmpty();
        assertThat(result.reasons()).containsKey(order.getId());
    }

    private Printer printer(String id) {
        return Printer.builder().id(id).kind("FDM").widthMm(220).depthMm(220).heightMm(250)
                .material("PLA").color("black").nozzleMicrons(400).online(true).build();
    }

    private PrintProfile profile(int pieces) {
        return PrintProfile.builder().id("B" + pieces).model("bracket").kind("FDM").material("PLA")
                .nozzleMicrons(400).widthMm(200).depthMm(180).heightMm(20).pieces(pieces).durationMinutes(90).build();
    }
}
