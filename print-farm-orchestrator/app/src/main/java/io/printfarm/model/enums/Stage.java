package io.printfarm.model.enums;

import java.util.EnumSet;
import java.util.Set;

public enum Stage {

    PLANNED, RESERVING, RELEASING, READY, STARTING, PRINTING, UNLOADING, UNKNOWN,
    SETTLING, DONE, CANCELLED, FAILED;

    public static final Set<Stage> ACTIVE = Set.copyOf(EnumSet.range(STARTING, SETTLING));
    public static final Set<Stage> OPEN = Set.copyOf(EnumSet.range(PLANNED, SETTLING));
}
