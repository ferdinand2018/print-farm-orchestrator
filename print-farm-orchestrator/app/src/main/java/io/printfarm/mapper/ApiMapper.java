package io.printfarm.mapper;

import io.printfarm.api.fleet.model.PrinterSpec;
import io.printfarm.api.fleet.model.ProfileSpec;
import io.printfarm.api.orders.model.AttemptView;
import io.printfarm.api.orders.model.OrderRequest;
import io.printfarm.model.Attempt;
import io.printfarm.model.OrderCommand;
import io.printfarm.model.PrintProfile;
import io.printfarm.model.Printer;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Mapper(componentModel = "spring")
public interface ApiMapper {

    OrderCommand toCommand(OrderRequest request);
    AttemptView toView(Attempt item);
    PrinterSpec toSpec(Printer printer);
    ProfileSpec toSpec(PrintProfile profile);
    PrintProfile toProfile(ProfileSpec spec);

    @Mapping(target = "lastSeen", ignore = true)
    Printer toPrinter(PrinterSpec spec);

    default Instant asInstant(OffsetDateTime date) {
        return date == null ? null : date.toInstant();
    }

    default OffsetDateTime asDate(Instant date) {
        return date == null ? null : date.atOffset(ZoneOffset.UTC);
    }
}
