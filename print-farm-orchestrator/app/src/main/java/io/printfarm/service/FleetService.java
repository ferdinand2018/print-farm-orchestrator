package io.printfarm.service;

import io.printfarm.exception.ApplicationException;
import io.printfarm.model.PrintProfile;
import io.printfarm.model.Printer;
import io.printfarm.model.enums.ErrorCode;
import io.printfarm.repository.PrintProfileRepository;
import io.printfarm.repository.PrinterRepository;
import io.printfarm.repository.ScheduleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class FleetService {

    private final PrinterRepository printers;
    private final PrintProfileRepository profiles;
    private final ProfileCatalogService catalog;
    private final ScheduleRepository schedules;

    public List<Printer> printers() {
        return printers.findAll();
    }

    public List<PrintProfile> profiles() {
        return catalog.list();
    }

    @Transactional
    public Printer add(Printer printer) {
        schedules.acquire().changed();
        if (printers.existsById(printer.getId())) {
            throw new ApplicationException(ErrorCode.DUPLICATE_PRINTER);
        }
        return printers.save(printer);
    }

    @Transactional
    public PrintProfile add(PrintProfile profile) {
        schedules.acquire().changed();
        if (profiles.existsById(profile.getId())) {
            throw new ApplicationException(ErrorCode.DUPLICATE_PROFILE);
        }
        return profiles.save(profile);
    }

    @Transactional
    public Printer setAvailability(String id, boolean online) {
        schedules.acquire().changed();
        var printer = printers.findById(id)
                .orElseThrow(() -> new ApplicationException(ErrorCode.PRINTER_NOT_FOUND));
        printer.setOnline(online);
        return printer;
    }
}
