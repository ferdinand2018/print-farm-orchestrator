package io.printfarm.service;

import io.printfarm.exception.ApplicationException;
import io.printfarm.model.Attempt;
import io.printfarm.model.PlanAssignment;
import io.printfarm.model.PlanInput;
import io.printfarm.model.PlanResult;
import io.printfarm.model.PrintOrder;
import io.printfarm.model.PrintProfile;
import io.printfarm.model.Printer;
import io.printfarm.model.enums.ErrorCode;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static java.util.Comparator.comparing;
import static java.util.Comparator.comparingInt;
import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.summingInt;
import static java.util.stream.Collectors.toMap;

@Service
public class PlannerService {

    private static final long UNLOADING_MINUTES = 10L;
    private static final Comparator<Choice> BATCH_COST = comparingInt(Choice::runs)
            .thenComparingLong(Choice::minutes);

    public PlanResult calculate(PlanInput input, boolean bySlack) {
        var capacity = availableCapacity(input);
        var result = new PlanResult(new ArrayList<>(), new LinkedHashMap<>());
        for (PrintOrder order : prioritize(input, bySlack)) {
            scheduleOrder(order, input.profiles(), capacity, result);
        }
        return result;
    }

    private Capacity availableCapacity(PlanInput input) {
        var printers = input.printers().stream().filter(Printer::isOnline).toList();
        var availableAt = printers.stream().collect(toMap(Printer::getId, printer -> input.anchor()));
        for (Attempt attempt : input.fixed()) {
            availableAt.computeIfPresent(attempt.getPrinterId(), (id, time) ->
                    time.isAfter(attempt.getEndAt()) ? time : attempt.getEndAt());
        }
        var committed = input.fixed().stream().collect(groupingBy(Attempt::getOrderId, summingInt(Attempt::getPieces)));
        return new Capacity(printers, availableAt, committed);
    }

    private List<PrintOrder> prioritize(PlanInput input, boolean bySlack) {
        var priorities = comparing(PrintOrder::isUrgent).reversed()
                .thenComparing(order -> bySlack ? latestStart(order, input.profiles()) : order.getDueAt())
                .thenComparing(PrintOrder::getCreatedAt)
                .thenComparing(PrintOrder::getId);
        return input.orders().stream().sorted(priorities).toList();
    }

    private Instant latestStart(PrintOrder order, List<PrintProfile> profiles) {
        int pieces = order.getQuantity() - order.getAccepted();
        long minutes = profiles.stream()
                .filter(profile -> profile.getModel().equals(order.getModel()))
                .mapToLong(profile -> minutesPerRun(profile) * Math.ceilDiv(pieces, profile.getPieces()))
                .min().orElse(0L);
        return order.getDueAt().minus(Duration.ofMinutes(minutes));
    }

    private void scheduleOrder(PrintOrder order,
                               List<PrintProfile> profiles,
                               Capacity capacity,
                               PlanResult result) {
        int remaining = order.getQuantity() - order.getAccepted() - capacity.committed().getOrDefault(order.getId(), 0);
        if (remaining <= 0) {
            return;
        }
        var matching = matchingProfiles(order, profiles);
        var usable = matching.stream().filter(profile -> capacity.supports(order, profile)).toList();
        if (!matching.isEmpty() && usable.isEmpty()) {
            result.reasons().put(order.getId(), "No online printer matches the profile, material and color");
            return;
        }
        var batches = split(remaining, usable);
        if (batches.isEmpty()) {
            result.reasons().put(order.getId(), "No combination of profiles produces exactly " + remaining + " parts");
            return;
        }
        for (var batch : batches) {
            result.slots().add(assign(order, batch, capacity));
        }
    }

    private List<PrintProfile> matchingProfiles(PrintOrder order, List<PrintProfile> profiles) {
        return profiles.stream()
                .filter(profile -> profile.getModel().equals(order.getModel()))
                .filter(profile -> profile.getMaterial().equals(order.getMaterial()))
                .sorted(comparing(PrintProfile::getId))
                .toList();
    }

    private PlanAssignment assign(PrintOrder order,
                                  PrintProfile profile,
                                  Capacity capacity) {
        var printer = capacity.earliestPrinter(order, profile);
        Instant start = capacity.availableAt().get(printer.getId());
        Instant end = start.plus(Duration.ofMinutes(minutesPerRun(profile)));
        capacity.availableAt().put(printer.getId(), end);
        long late = Math.max(0, Duration.between(order.getDueAt(), end).toMinutes());
        return new PlanAssignment(order.getId(), printer, profile, start, end, late);
    }

    private long minutesPerRun(PrintProfile profile) {
        return profile.getDurationMinutes() + UNLOADING_MINUTES;
    }

    // One entry per reachable part count. Minimize the number of plates first, then their total print time.
    List<PrintProfile> split(int pieces, List<PrintProfile> candidates) {
        var best = new Choice[pieces + 1];
        best[0] = new Choice(null, 0, 0);
        for (int count = 1; count <= pieces; count++) {
            best[count] = cheapestCombination(count, candidates, best);
        }
        return reconstructBatches(pieces, best);
    }

    private Choice cheapestCombination(int count,
                                       List<PrintProfile> candidates,
                                       Choice[] best) {
        Choice cheapest = null;
        for (PrintProfile profile : candidates) {
            int remainder = count - profile.getPieces();
            if (remainder < 0 || best[remainder] == null) {
                continue;
            }
            Choice next = best[remainder].append(profile);
            if (cheapest == null || BATCH_COST.compare(next, cheapest) < 0) {
                cheapest = next;
            }
        }
        return cheapest;
    }

    private List<PrintProfile> reconstructBatches(int pieces, Choice[] best) {
        if (best[pieces] == null) {
            return List.of();
        }
        var batches = new ArrayList<PrintProfile>(best[pieces].runs());
        while (pieces > 0) {
            PrintProfile profile = best[pieces].profile();
            batches.add(profile);
            pieces -= profile.getPieces();
        }
        return batches;
    }

    private record Capacity(List<Printer> printers,
                            Map<String, Instant> availableAt,
                            Map<UUID, Integer> committed) {

        boolean supports(PrintOrder order, PrintProfile profile) {
            return printers.stream().anyMatch(printer -> fits(order, profile, printer));
        }

        Printer earliestPrinter(PrintOrder order, PrintProfile profile) {
            return printers.stream()
                    .filter(printer -> fits(order, profile, printer))
                    .min(comparing((Printer printer) -> availableAt.get(printer.getId())).thenComparing(Printer::getId))
                    .orElseThrow(() -> new ApplicationException(ErrorCode.INTERNAL_SERVER_ERROR));
        }

        private boolean fits(PrintOrder order,
                             PrintProfile profile,
                             Printer printer) {
            return printer.getColor().equals(order.getColor())
                    && printer.getMaterial().equals(order.getMaterial())
                    && printer.getKind().equals(profile.getKind())
                    && printer.getNozzleMicrons() == profile.getNozzleMicrons()
                    && printer.getWidthMm() >= profile.getWidthMm()
                    && printer.getDepthMm() >= profile.getDepthMm()
                    && printer.getHeightMm() >= profile.getHeightMm();
        }
    }

    private record Choice(PrintProfile profile,
                          int runs,
                          long minutes) {

        Choice append(PrintProfile next) {
            return new Choice(next, runs + 1, minutes + next.getDurationMinutes());
        }
    }
}
