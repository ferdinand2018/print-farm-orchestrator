package io.printfarm.constants;

import lombok.experimental.UtilityClass;

import java.util.Set;
import java.util.regex.Pattern;

@UtilityClass
public class PartnerConstants {

    public static final String PRINTER = "printer";
    public static final String CATALOG = "catalog";
    public static final String WAREHOUSE = "warehouse";
    public static final String PRINTER_JOB = "PRINTER_JOB";
    public static final String PRINTER_START = "PRINTER_START";
    public static final String MATERIAL_LOOKUP = "MATERIAL_LOOKUP";
    public static final String RESERVE = "RESERVE";
    public static final String SETTLE = "SETTLE";
    public static final String RELEASE = "RELEASE";
    public static final String STATUS = "STATUS";
    public static final String RESERVATION_ACTION = FarmConstants.WAREHOUSE_NAMESPACE + ":Reservation";
    public static final String PRINTER_PATH = "/printers/";
    public static final String API_KEY_HEADER = "X-Api-Key";
    public static final String PRINTER_ID_FIELD = "printerId";
    public static final String MATERIAL_FIELD = "code";

    public static final Pattern PRINTER_ID = Pattern.compile("[A-Za-z0-9_-]{1,80}");
    public static final Pattern GCODE = Pattern.compile("[A-Za-z0-9_][A-Za-z0-9_.-]{0,153}\\.gcode",
            Pattern.CASE_INSENSITIVE);
    public static final Set<String> ACTIVE_STATES =
            Set.of("Printing", "Starting", "Pausing", "Paused", "Resuming", "Finishing");
}
