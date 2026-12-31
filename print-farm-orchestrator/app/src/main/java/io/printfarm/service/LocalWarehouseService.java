package io.printfarm.service;

import io.printfarm.clients.Warehouse;
import io.printfarm.exception.ApplicationException;
import io.printfarm.exception.ValidationException;
import io.printfarm.model.Booking;
import io.printfarm.model.Spool;
import io.printfarm.model.enums.ErrorCode;
import io.printfarm.repository.BookingRepository;
import io.printfarm.repository.SpoolRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.partners.enabled", havingValue = "false")
public class LocalWarehouseService implements Warehouse {

    private final SpoolRepository spools;
    private final BookingRepository bookings;

    @Override
    @Transactional
    public boolean reserve(UUID attemptId,
                           String spoolId,
                           int grams) {
        var spool = lockSpool(spoolId);
        var booking = bookings.findById(attemptId);
        if (booking.isPresent()) {
            var old = booking.get();
            return old.getGrams() == grams && old.getSpoolId().equals(spoolId) && old.getUsed() == null;
        }
        if (grams <= 0 || spool.getAvailable() < grams) {
            return false;
        }
        spool.setAvailable(spool.getAvailable() - grams);
        bookings.save(new Booking(attemptId, spoolId, grams, null));
        return true;
    }

    @Override
    @Transactional
    public void settle(UUID attemptId, int usedGrams) {
        var spool = lockSpool(bookings.spoolId(attemptId));
        var booking = bookings.findById(attemptId)
                .orElseThrow(() -> new ApplicationException(ErrorCode.INVALID_ATTEMPT_STATE));
        validateUsage(booking, usedGrams);
        if (booking.getUsed() == null) {
            spool.setAvailable(spool.getAvailable() + booking.getGrams() - usedGrams);
            booking.setUsed(usedGrams);
        }
    }

    private void validateUsage(Booking booking, int usedGrams) {
        if (usedGrams < 0 || usedGrams > booking.getGrams()) {
            throw new ValidationException("Invalid usage");
        }
        if (booking.getUsed() != null && booking.getUsed() != usedGrams) {
            throw new ApplicationException(ErrorCode.INVALID_ATTEMPT_STATE);
        }
    }

    private Spool lockSpool(String spoolId) {
        return spools.acquire(spoolId)
                .orElseThrow(() -> new ApplicationException(ErrorCode.INTERNAL_SERVER_ERROR));
    }
}
