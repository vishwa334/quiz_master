package com.project.quizmasterbackend.imports;

import com.project.quizmasterbackend.email.EmailService;
import com.project.quizmasterbackend.imports.CsvImportParser.RawRow;
import com.project.quizmasterbackend.models.Department;
import com.project.quizmasterbackend.models.DepartmentStatus;
import com.project.quizmasterbackend.models.ImportRowOutcome;
import com.project.quizmasterbackend.models.MembershipRole;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import static com.project.quizmasterbackend.imports.ImportColumns.*;

/**
 * Validates the rows of one file against the college, in file order. Pure logic: everything it needs from the database
 * comes through {@link Lookups}. A row only "claims" its email, username and registration number when it is valid, so
 * a later row repeating them is the duplicate (and an invalid first row does not block a corrected second row).
 * The same class runs at preview and again at commit, so both agree.
 */
public final class MemberImportValidator {

    /** An account that already has this email. */
    public record ExistingUser(long userId, String username, boolean platformAdmin, Set<MembershipRole> rolesInCollege) {
    }

    /** What the validator needs to know about the college and the user base. Names and emails are passed lower-case. */
    public interface Lookups {
        /** Department of this college by lower-case name (any status), or null. */
        Department department(String lowerName);

        /** The user with this lower-case email, or null. */
        ExistingUser userByEmail(String lowerEmail);

        boolean usernameTaken(String username);

        boolean registrationNoTaken(String lowerRegistrationNo);
    }

    /** A row that can be imported, with every value cleaned. existingUserId is null for a new account. */
    public record Validated(MembershipRole role, String firstName, String lastName, String email, String username,
                            List<Department> departments, String registrationNo, String phone, Long existingUserId) {
    }

    /** generatedUsername is set only when the file left the username blank for a new account; data is null for ERROR rows. */
    public record Result(int rowNo, ImportRowOutcome outcome, Map<String, String> errors, String generatedUsername,
                         Validated data) {
    }

    static final Pattern USERNAME_PATTERN = Pattern.compile("[A-Za-z0-9._@-]{3,100}");

    private final Lookups lookups;
    private final Set<String> claimedEmails = new HashSet<>();
    private final Set<String> claimedUsernames = new HashSet<>();
    private final Set<String> claimedRegistrationNos = new HashSet<>();

    public MemberImportValidator(Lookups lookups) {
        this.lookups = lookups;
    }

    public Result validate(RawRow row) {
        Map<String, String> errors = new LinkedHashMap<>();

        MembershipRole role = parseRole(row.get(ROLE), errors);
        String firstName = required(row.get(FIRST_NAME), FIRST_NAME, 100, errors);
        String lastName = optional(row.get(LAST_NAME), LAST_NAME, 100, errors);
        String phone = optional(row.get(PHONE), PHONE, 20, errors);
        String email = parseEmail(row.get(EMAIL), errors);
        String givenUsername = parseUsername(row.get(USERNAME), errors);
        List<Department> departments = parseDepartments(row.get(DEPARTMENTS), role, errors);
        String registrationNo = parseRegistrationNo(row.get(REGISTRATION_NO), role, errors);
        if (row.extraCells()) add(errors, "row", "has more cells than the header has columns");

        String lowerEmail = email == null ? null : email.toLowerCase(Locale.ROOT);
        ExistingUser existing = null;
        if (lowerEmail != null) {
            if (claimedEmails.contains(lowerEmail)) {
                add(errors, EMAIL, "appears more than once in the file");
            } else {
                existing = lookups.userByEmail(lowerEmail);
                if (existing != null && existing.platformAdmin()) {
                    add(errors, EMAIL, "belongs to a platform admin account, which cannot be a member of a college");
                } else if (existing != null && role != null && existing.rolesInCollege().contains(role)) {
                    add(errors, EMAIL, "already has the " + role.name() + " role in this college");
                }
            }
        }
        if (registrationNo != null) {
            String lowerReg = registrationNo.toLowerCase(Locale.ROOT);
            if (claimedRegistrationNos.contains(lowerReg)) {
                add(errors, REGISTRATION_NO, "appears more than once in the file");
            } else if (lookups.registrationNoTaken(lowerReg)) {
                add(errors, REGISTRATION_NO, "is already used in this college");
            }
        }

        // A username only matters for a new account; an existing user keeps theirs.
        String username = existing != null ? existing.username() : givenUsername;
        String generated = null;
        if (existing == null && givenUsername != null) {
            String lower = givenUsername.toLowerCase(Locale.ROOT);
            if (claimedUsernames.contains(lower)) add(errors, USERNAME, "appears more than once in the file");
            else if (lookups.usernameTaken(givenUsername)) add(errors, USERNAME, "is already taken");
        } else if (existing == null && givenUsername == null && email != null && errors.isEmpty()) {
            generated = generateUsername(email);
            username = generated;
        }

        if (!errors.isEmpty()) return new Result(row.rowNo(), ImportRowOutcome.ERROR, errors, null, null);

        // Valid: claim the unique values for the rows that follow.
        claimedEmails.add(lowerEmail);
        if (registrationNo != null) claimedRegistrationNos.add(registrationNo.toLowerCase(Locale.ROOT));
        if (existing == null) claimedUsernames.add(username.toLowerCase(Locale.ROOT));
        Validated data = new Validated(role, firstName, lastName, email, username, departments, registrationNo, phone,
                existing == null ? null : existing.userId());
        return new Result(row.rowNo(), existing == null ? ImportRowOutcome.VALID : ImportRowOutcome.EXISTING_USER,
                Map.of(), generated, data);
    }

    // ---------------------------------------------------------------- username generation

    /** Email local part reduced to letters, digits and . _ - (lower-case, at least 3 characters); +2, +3 ... when taken. */
    public static String usernameBase(String email) {
        int at = email.indexOf('@');
        String local = (at < 0 ? email : email.substring(0, at)).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9._-]", "");
        if (local.length() > 90) local = local.substring(0, 90);
        if (local.length() < 3) local = "user" + local;
        return local;
    }

    private String generateUsername(String email) {
        String base = usernameBase(email);
        String candidate = base;
        for (int n = 2; isTaken(candidate); n++) candidate = base + n;
        return candidate;
    }

    private boolean isTaken(String candidate) {
        return claimedUsernames.contains(candidate.toLowerCase(Locale.ROOT)) || lookups.usernameTaken(candidate);
    }

    // ---------------------------------------------------------------- field rules

    private static MembershipRole parseRole(String raw, Map<String, String> errors) {
        if (raw.isEmpty()) {
            add(errors, ROLE, "is required (TEACHER or STUDENT)");
            return null;
        }
        String r = raw.toUpperCase(Locale.ROOT);
        if (r.equals("TEACHER")) return MembershipRole.TEACHER;
        if (r.equals("STUDENT")) return MembershipRole.STUDENT;
        add(errors, ROLE, "must be TEACHER or STUDENT");
        return null;
    }

    private static String required(String value, String column, int max, Map<String, String> errors) {
        if (value.isEmpty()) {
            add(errors, column, "is required");
            return null;
        }
        return optional(value, column, max, errors);
    }

    private static String optional(String value, String column, int max, Map<String, String> errors) {
        if (value.isEmpty()) return null;
        if (value.length() > max) {
            add(errors, column, "must be " + max + " characters or fewer");
            return null;
        }
        return value;
    }

    private static String parseEmail(String value, Map<String, String> errors) {
        if (value.isEmpty()) {
            add(errors, EMAIL, "is required");
            return null;
        }
        if (value.length() > 255) {
            add(errors, EMAIL, "must be 255 characters or fewer");
            return null;
        }
        if (!EmailService.isValidAddress(value)) {
            add(errors, EMAIL, "is not a valid email address");
            return null;
        }
        return value;
    }

    private static String parseUsername(String value, Map<String, String> errors) {
        if (value.isEmpty()) return null;
        if (!USERNAME_PATTERN.matcher(value).matches()) {
            add(errors, USERNAME, "must be 3-100 characters: letters, digits and . _ @ - only");
            return null;
        }
        return value;
    }

    private List<Department> parseDepartments(String value, MembershipRole role, Map<String, String> errors) {
        Set<String> names = new LinkedHashSet<>();
        Set<String> seen = new HashSet<>();
        for (String part : value.split(";")) {
            String name = part.trim();
            if (!name.isEmpty() && seen.add(name.toLowerCase(Locale.ROOT))) names.add(name);
        }
        if (names.isEmpty()) {
            add(errors, DEPARTMENTS, "is required");
            return List.of();
        }
        List<Department> found = new ArrayList<>();
        for (String name : names) {
            Department d = lookups.department(name.toLowerCase(Locale.ROOT));
            String shown = name.length() > 60 ? name.substring(0, 60) + "..." : name;
            if (d == null) add(errors, DEPARTMENTS, "unknown department \"" + shown + "\"");
            else if (d.getStatus() == DepartmentStatus.ARCHIVED) add(errors, DEPARTMENTS, "department \"" + shown + "\" is archived");
            else found.add(d);
        }
        if (role != null && !errors.containsKey(DEPARTMENTS) && !role.acceptsDepartmentCount(found.size())) {
            add(errors, DEPARTMENTS, role == MembershipRole.STUDENT ? "a student belongs to exactly one department"
                    : "a teacher needs at least one department");
        }
        return found;
    }

    private static String parseRegistrationNo(String value, MembershipRole role, Map<String, String> errors) {
        if (role != MembershipRole.STUDENT) return null; // teachers have no registration number
        if (value.isEmpty()) {
            add(errors, REGISTRATION_NO, "is required for students");
            return null;
        }
        return optional(value, REGISTRATION_NO, 50, errors);
    }

    /** Several messages for one column are joined with "; ". */
    private static void add(Map<String, String> errors, String column, String message) {
        errors.merge(column, message, (a, b) -> a + "; " + b);
    }
}
