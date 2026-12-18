package com.project.quizmasterbackend.imports;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The columns of the member CSV: canonical names, accepted aliases and the header normalisation. */
public final class ImportColumns {

    public static final String ROLE = "role";
    public static final String FIRST_NAME = "first_name";
    public static final String LAST_NAME = "last_name";
    public static final String EMAIL = "email";
    public static final String USERNAME = "username";
    public static final String DEPARTMENTS = "departments";
    public static final String REGISTRATION_NO = "registration_no";
    public static final String PHONE = "phone";

    /** Canonical columns in the order used by the template and by errors.csv. */
    public static final List<String> ALL = List.of(ROLE, FIRST_NAME, LAST_NAME, EMAIL, USERNAME, DEPARTMENTS, REGISTRATION_NO, PHONE);

    /** Columns that must exist in the header (registration_no is required per row, for students only). */
    public static final List<String> REQUIRED = List.of(ROLE, FIRST_NAME, EMAIL, DEPARTMENTS);

    private static final Map<String, String> ALIASES = Map.ofEntries(
            Map.entry("firstname", FIRST_NAME), Map.entry("first", FIRST_NAME), Map.entry("given_name", FIRST_NAME),
            Map.entry("lastname", LAST_NAME), Map.entry("last", LAST_NAME), Map.entry("surname", LAST_NAME),
            Map.entry("family_name", LAST_NAME),
            Map.entry("e_mail", EMAIL), Map.entry("email_address", EMAIL),
            Map.entry("user_name", USERNAME), Map.entry("login", USERNAME),
            Map.entry("department", DEPARTMENTS), Map.entry("dept", DEPARTMENTS), Map.entry("depts", DEPARTMENTS),
            Map.entry("registrationno", REGISTRATION_NO), Map.entry("registration_number", REGISTRATION_NO),
            Map.entry("reg_no", REGISTRATION_NO), Map.entry("regno", REGISTRATION_NO), Map.entry("roll_no", REGISTRATION_NO),
            Map.entry("phone_number", PHONE), Map.entry("mobile", PHONE), Map.entry("telephone", PHONE));

    private ImportColumns() {
    }

    /** Lower-cases, trims, turns spaces and hyphens into "_" and maps an alias to its canonical name (null: not a known column). */
    public static String canonical(String header) {
        if (header == null) return null;
        String h = header.replace("\uFEFF", "").trim().toLowerCase(Locale.ROOT).replaceAll("[\\s\\-]+", "_");
        if (ALL.contains(h)) return h;
        return ALIASES.get(h);
    }
}
