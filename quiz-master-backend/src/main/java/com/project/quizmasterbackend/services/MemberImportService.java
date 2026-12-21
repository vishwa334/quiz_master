package com.project.quizmasterbackend.services;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.dto.ImportRowView;
import com.project.quizmasterbackend.dto.ImportView;
import com.project.quizmasterbackend.email.EmailRequest;
import com.project.quizmasterbackend.email.EmailService;
import com.project.quizmasterbackend.email.MailAfterCommit;
import com.project.quizmasterbackend.exceptions.ConflictException;
import com.project.quizmasterbackend.exceptions.GoneException;
import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.imports.CredentialCipher;
import com.project.quizmasterbackend.imports.CsvImportParser;
import com.project.quizmasterbackend.imports.CsvImportParser.RawRow;
import com.project.quizmasterbackend.imports.CsvWriter;
import com.project.quizmasterbackend.imports.ImportColumns;
import com.project.quizmasterbackend.imports.MemberImportValidator;
import com.project.quizmasterbackend.imports.MemberImportValidator.ExistingUser;
import com.project.quizmasterbackend.imports.MemberImportValidator.Validated;
import com.project.quizmasterbackend.models.AuditAction;
import com.project.quizmasterbackend.models.CredentialsState;
import com.project.quizmasterbackend.models.Department;
import com.project.quizmasterbackend.models.ImportRowOutcome;
import com.project.quizmasterbackend.models.ImportRowResult;
import com.project.quizmasterbackend.models.ImportStatus;
import com.project.quizmasterbackend.models.MemberImport;
import com.project.quizmasterbackend.models.MemberImportCredential;
import com.project.quizmasterbackend.models.MemberImportRow;
import com.project.quizmasterbackend.models.MembershipRole;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.repository.DepartmentRepository;
import com.project.quizmasterbackend.repository.MemberImportCredentialRepository;
import com.project.quizmasterbackend.repository.MemberImportRepository;
import com.project.quizmasterbackend.repository.MemberImportRowRepository;
import com.project.quizmasterbackend.repository.MembershipRepository;
import com.project.quizmasterbackend.repository.OrganisationRepository;
import com.project.quizmasterbackend.repository.UserRepository;
import com.project.quizmasterbackend.support.CursorPaging;
import com.project.quizmasterbackend.support.TempPasswordGenerator;
import com.project.quizmasterbackend.tenant.TenantContext;
import com.project.quizmasterbackend.tenant.TenantLookup;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Bulk member import for a college admin: upload and preview (nothing is created), then commit (accounts and
 * memberships in one transaction), cancel, history, errors.csv and the one-time credentials download. The organisation
 * always comes from the TenantContext; an import of another college is a 404. Rules for single "add member" are reused
 * (UserProvisioningService, MembershipService), not copied.
 */
@Service
public class MemberImportService {

    private static final Logger log = LoggerFactory.getLogger(MemberImportService.class);

    /** An import can be committed for 24 hours after upload; credentials can be downloaded for 24 hours after commit. */
    static final Duration WINDOW = Duration.ofHours(24);

    private final MemberImportRepository imports;
    private final MemberImportRowRepository rows;
    private final MemberImportCredentialRepository credentials;
    private final UserRepository users;
    private final DepartmentRepository departments;
    private final MembershipRepository memberships;
    private final OrganisationRepository organisations;
    private final UserProvisioningService provisioning;
    private final MembershipService membershipService;
    private final AuditService audit;
    private final TenantLookup lookup;
    private final EmailService emails;
    private final MailAfterCommit mail;
    private final CredentialCipher cipher;
    private final ObjectMapper json;
    private final String publicBaseUrl;

    public MemberImportService(MemberImportRepository imports, MemberImportRowRepository rows,
                               MemberImportCredentialRepository credentials, UserRepository users,
                               DepartmentRepository departments, MembershipRepository memberships,
                               OrganisationRepository organisations, UserProvisioningService provisioning,
                               MembershipService membershipService, AuditService audit, TenantLookup lookup,
                               EmailService emails, MailAfterCommit mail, CredentialCipher cipher, ObjectMapper json,
                               @Value("${app.public-base-url:http://localhost:3000}") String publicBaseUrl) {
        this.imports = imports;
        this.rows = rows;
        this.credentials = credentials;
        this.users = users;
        this.departments = departments;
        this.memberships = memberships;
        this.organisations = organisations;
        this.provisioning = provisioning;
        this.membershipService = membershipService;
        this.audit = audit;
        this.lookup = lookup;
        this.emails = emails;
        this.mail = mail;
        this.cipher = cipher;
        this.json = json;
        this.publicBaseUrl = publicBaseUrl.replaceAll("/+$", "");
    }

    // ---------------------------------------------------------------- template

    /** Header plus two example rows. */
    public byte[] template() {
        CsvWriter w = new CsvWriter().row(ImportColumns.ALL);
        w.row("TEACHER", "Asha", "Rao", "asha.rao@example.edu", "", "Mathematics;Physics", "", "9876543210");
        w.row("STUDENT", "Ravi", "Kumar", "ravi.kumar@example.edu", "", "Computer Science", "CS2026-001", "");
        return w.bytes();
    }

    // ---------------------------------------------------------------- preview

    /** Parses and validates the file and stores it. Nothing is created yet. */
    @Transactional
    public ImportView preview(String fileName, byte[] content) {
        TenantContext ctx = lookup.requireOrganisation();
        long orgId = ctx.organisationId();
        List<RawRow> raw = CsvImportParser.parse(content);

        DbLookups lookups = new DbLookups(orgId, raw);
        MemberImportValidator validator = new MemberImportValidator(lookups);
        List<MemberImportValidator.Result> results = new ArrayList<>(raw.size());
        for (RawRow r : raw) results.add(validator.validate(r));

        MemberImport imp = new MemberImport();
        imp.setOrganisationId(orgId);
        imp.setCreatedBy(ctx.userId());
        imp.setFileName(cleanFileName(fileName));
        imp.setExpiresAt(Instant.now().plus(WINDOW));
        imp.setTotalRows(results.size());
        setCounts(imp, results);
        imports.save(imp);

        List<MemberImportRow> toSave = new ArrayList<>(raw.size());
        for (int i = 0; i < raw.size(); i++) {
            MemberImportRow row = new MemberImportRow();
            row.setImportId(imp.getId());
            row.setRowNo(raw.get(i).rowNo());
            applyResult(row, results.get(i));
            row.setPayload(toJson(raw.get(i).cells()));
            toSave.add(row);
        }
        rows.saveAll(toSave);
        return view(imp);
    }

    // ---------------------------------------------------------------- read

    @Transactional(readOnly = true)
    public ImportView get(long id) {
        return view(find(id));
    }

    /** Newest first. */
    @Transactional(readOnly = true)
    public CursorPage<ImportView> list(Long cursor, int limit) {
        long orgId = lookup.organisationId();
        Specification<MemberImport> spec = (root, query, cb) -> cb.equal(root.get("organisationId"), orgId);
        List<MemberImport> fetched = CursorPaging.fetch(imports, spec, cursor, limit);
        return CursorPaging.page(fetched, limit, MemberImport::getId, this::views);
    }

    /** Rows in file order; the cursor is the id of the last row of the previous page. */
    @Transactional(readOnly = true)
    public CursorPage<ImportRowView> rows(long id, ImportRowOutcome outcome, Long cursor, int limit) {
        find(id);
        long after = cursor == null ? 0 : cursor;
        PageRequest page = PageRequest.of(0, limit + 1);
        List<MemberImportRow> fetched = outcome == null
                ? rows.pageAfter(id, after, page)
                : rows.pageAfterWithOutcome(id, outcome, after, page);
        boolean more = fetched.size() > limit;
        List<MemberImportRow> pageRows = more ? fetched.subList(0, limit) : fetched;
        return new CursorPage<>(pageRows.stream().map(this::rowView).toList(),
                more ? pageRows.get(pageRows.size() - 1).getId() : null);
    }

    /** The rows with errors: the original columns plus an "errors" column, ready to correct and upload again. */
    @Transactional(readOnly = true)
    public byte[] errorsCsv(long id) {
        find(id);
        List<String> header = new ArrayList<>(ImportColumns.ALL);
        header.add("errors");
        CsvWriter w = new CsvWriter().row(header);
        for (MemberImportRow r : rows.findByImportIdAndOutcomeOrderByRowNo(id, ImportRowOutcome.ERROR)) {
            Map<String, String> cells = fromJson(r.getPayload());
            List<String> line = new ArrayList<>();
            for (String c : ImportColumns.ALL) line.add(cells.getOrDefault(c, ""));
            line.add(errorsText(fromJson(r.getErrors())));
            w.row(line);
        }
        return w.bytesWithBom();
    }

    // ---------------------------------------------------------------- cancel

    @Transactional
    public ImportView cancel(long id) {
        TenantContext ctx = lookup.requireOrganisation();
        MemberImport imp = lockedImport(id, ctx);
        imp.moveTo(ImportStatus.CANCELLED);
        audit.record(ctx.userId(), ctx.organisationId(), AuditAction.IMPORT_CANCELLED, "MEMBER_IMPORT", imp.getId(),
                "rows=" + imp.getTotalRows());
        return view(imp);
    }

    // ---------------------------------------------------------------- commit

    /**
     * Creates the accounts and memberships for the VALID and EXISTING_USER rows in ONE transaction. Rows are validated
     * again first; a row that became invalid since the preview is marked ERROR and skipped. Invitation emails go to the
     * outbox in the same transaction (never with a password); the temporary passwords are kept encrypted for the one
     * download.
     */
    @Transactional
    public ImportView commit(long id) {
        TenantContext ctx = lookup.requireOrganisation();
        long orgId = ctx.organisationId();
        MemberImport imp = lockedImport(id, ctx);
        imp.getStatus().requireMoveTo(ImportStatus.IMPORTED);
        Instant now = Instant.now();
        imp.requireNotPastExpiry(now);

        List<MemberImportRow> all = rows.findByImportIdOrderByRowNo(id);
        List<MemberImportRow> candidates = all.stream().filter(r -> r.getOutcome() != ImportRowOutcome.ERROR).toList();
        List<RawRow> raw = candidates.stream().map(r -> new RawRow(r.getRowNo(), fromJson(r.getPayload()), false)).toList();

        DbLookups lookups = new DbLookups(orgId, raw);
        MemberImportValidator validator = new MemberImportValidator(lookups);
        List<MemberImportValidator.Result> results = new ArrayList<>(raw.size());
        for (RawRow r : raw) results.add(validator.validate(r));

        // BCrypt is slow on purpose: hash all temporary passwords of the new accounts in parallel first.
        List<Integer> newAccounts = new ArrayList<>();
        for (int i = 0; i < results.size(); i++) {
            if (results.get(i).outcome() == ImportRowOutcome.VALID) newAccounts.add(i);
        }
        List<String> passwords = newAccounts.stream().map(i -> TempPasswordGenerator.generate()).toList();
        List<String> hashes = passwords.parallelStream().map(provisioning::encode).toList();
        Map<Long, User> existingUsers = users.findAllById(results.stream().map(r -> r.data() == null ? null : r.data().existingUserId())
                .filter(java.util.Objects::nonNull).collect(Collectors.toSet())).stream()
                .collect(Collectors.toMap(User::getUserId, u -> u));

        String collegeName = organisations.findById(orgId).orElseThrow(() -> new NotFoundException("Organisation", orgId)).getName();
        int created = 0, added = 0, nextAccount = 0;
        List<Invite> invites = new ArrayList<>();
        for (int i = 0; i < results.size(); i++) {
            MemberImportValidator.Result res = results.get(i);
            MemberImportRow row = candidates.get(i);
            if (res.outcome() == ImportRowOutcome.ERROR) continue;
            Validated d = res.data();
            User user;
            if (res.outcome() == ImportRowOutcome.VALID) {
                String temporary = passwords.get(nextAccount);
                user = provisioning.createWithEncodedTemporaryPassword(d.firstName(), d.lastName(), d.email(), d.username(),
                        d.phone(), hashes.get(nextAccount));
                nextAccount++;
                credentials.save(credential(imp.getId(), row.getRowNo(), user, temporary));
                created++;
            } else {
                user = existingUsers.get(d.existingUserId());
                if (user == null) throw new IllegalStateException("Existing user disappeared during the import");
                added++;
            }
            membershipService.createActiveMembership(user, orgId, d.role(), d.registrationNo(), new LinkedHashSet<>(d.departments()));
            invites.add(new Invite(row.getRowNo(), d, user.getUsername()));
        }

        for (int i = 0; i < results.size(); i++) {
            applyResult(candidates.get(i), results.get(i));
            candidates.get(i).setResult(results.get(i).outcome() == ImportRowOutcome.VALID ? ImportRowResult.CREATED
                    : results.get(i).outcome() == ImportRowOutcome.EXISTING_USER ? ImportRowResult.ADDED : ImportRowResult.SKIPPED);
        }
        for (MemberImportRow r : all) if (r.getOutcome() == ImportRowOutcome.ERROR) r.setResult(ImportRowResult.SKIPPED);
        rows.saveAll(all);

        int skipped = all.size() - created - added;
        imp.setCreatedCount(created);
        imp.setAddedCount(added);
        imp.setSkippedCount(skipped);
        imp.setValidRows(created);
        imp.setExistingUserRows(added);
        imp.setErrorRows(skipped);
        imp.moveTo(ImportStatus.IMPORTED);
        imp.setCommittedAt(now);
        imp.setCommittedBy(ctx.userId());
        if (created > 0) {
            imp.setCredentialsState(CredentialsState.AVAILABLE);
            imp.setCredentialsExpiresAt(now.plus(WINDOW));
        }
        imports.save(imp);
        audit.record(ctx.userId(), orgId, AuditAction.MEMBERS_IMPORTED, "MEMBER_IMPORT", imp.getId(),
                "created=" + created + ", added=" + added + ", skipped=" + skipped + ", rows=" + all.size());

        queueEmails(ctx, imp, collegeName, invites, created, added, skipped);
        return view(imp);
    }

    private record Invite(int rowNo, Validated data, String username) {
    }

    private void queueEmails(TenantContext ctx, MemberImport imp, String collegeName, List<Invite> invites,
                             int created, int added, int skipped) {
        String loginLink = publicBaseUrl + "/login";
        List<Runnable> jobs = new java.util.ArrayList<>(invites.size() + 1);
        for (Invite inv : invites) {
            Validated d = inv.data();
            String name = d.lastName() == null ? d.firstName() : d.firstName() + " " + d.lastName();
            jobs.add(() -> emails.queue(new EmailRequest("member-invite", Map.of(
                    "recipientName", name,
                    "collegeName", collegeName,
                    "roleLabel", d.role() == MembershipRole.TEACHER ? "a teacher" : "a student",
                    "loginLink", loginLink,
                    "username", inv.username()),
                    d.email(), name, ctx.organisationId(), ctx.userId(), "invite:" + imp.getId() + ":" + inv.rowNo())));
        }
        User actor = users.findById(ctx.userId()).orElse(null);
        if (actor != null && EmailService.isValidAddress(actor.getEmail())) {
            String actorName = actor.getLastName() == null || actor.getLastName().isBlank()
                    ? String.valueOf(actor.getFirstName()) : actor.getFirstName() + " " + actor.getLastName();
            jobs.add(() -> emails.queue(new EmailRequest("import-finished", Map.of(
                    "recipientName", actorName,
                    "collegeName", collegeName,
                    "createdCount", Integer.toString(created),
                    "addedCount", Integer.toString(added),
                    "skippedCount", Integer.toString(skipped),
                    "reviewLink", publicBaseUrl + "/college/imports/" + imp.getId()),
                    actor.getEmail(), actorName, ctx.organisationId(), ctx.userId(), "import-finished:" + imp.getId())));
        }
        mail.queue("member-import", jobs);
    }

    private MemberImportCredential credential(long importId, int rowNo, User user, String temporaryPassword) {
        MemberImportCredential c = new MemberImportCredential();
        c.setImportId(importId);
        c.setRowNo(rowNo);
        c.setUsername(user.getUsername());
        c.setEmail(user.getEmail());
        c.setPasswordEnc(cipher.encrypt(temporaryPassword, importId + ":" + rowNo));
        return c;
    }

    // ---------------------------------------------------------------- one-time credentials

    /**
     * username,email,temporary_password of the accounts this import created. Works exactly once: the encrypted values
     * are deleted in the same transaction. 410 CREDENTIALS_ALREADY_DOWNLOADED afterwards, 410 CREDENTIALS_EXPIRED after 24 h.
     */
    @Transactional
    public byte[] downloadCredentials(long id) {
        TenantContext ctx = lookup.requireOrganisation();
        MemberImport imp = lockedImport(id, ctx);
        switch (imp.getCredentialsState()) {
            case DOWNLOADED -> throw new GoneException("CREDENTIALS_ALREADY_DOWNLOADED",
                    "The credentials of this import were already downloaded; they cannot be downloaded again");
            case EXPIRED -> throw new GoneException("CREDENTIALS_EXPIRED",
                    "The credentials of this import expired 24 hours after the import and were deleted");
            case NONE -> throw new ConflictException(imp.getStatus() == ImportStatus.IMPORTED
                    ? "This import created no new accounts, so there are no credentials to download"
                    : "Credentials exist only after the import has been committed");
            default -> { }
        }
        if (imp.getCredentialsExpiresAt() != null && !imp.getCredentialsExpiresAt().isAfter(Instant.now())) {
            throw new GoneException("CREDENTIALS_EXPIRED", "The credentials of this import expired 24 hours after the import and were deleted");
        }
        List<MemberImportCredential> list = credentials.findByImportIdOrderByRowNo(id);
        CsvWriter w = new CsvWriter().row("username", "email", "temporary_password");
        for (MemberImportCredential c : list) {
            w.row(c.getUsername(), c.getEmail(), cipher.decrypt(c.getPasswordEnc(), id + ":" + c.getRowNo()));
        }
        credentials.deleteByImport(id);
        imp.setCredentialsState(CredentialsState.DOWNLOADED);
        imp.setCredentialsExpiresAt(null);
        imports.save(imp);
        audit.record(ctx.userId(), ctx.organisationId(), AuditAction.IMPORT_CREDENTIALS_DOWNLOADED, "MEMBER_IMPORT", id,
                "accounts=" + list.size());
        return w.bytes();
    }

    // ---------------------------------------------------------------- scheduler

    /** Hourly: PREVIEWED imports older than 24 h become EXPIRED; credentials older than 24 h are deleted. */
    @Transactional
    public void expireDue() {
        Instant now = Instant.now();
        int expired = imports.expirePreviewed(now);
        List<Long> due = imports.findCredentialsDue(now);
        if (!due.isEmpty()) {
            credentials.deleteByImports(due);
            imports.markCredentialsExpired(due);
        }
        if (expired > 0 || !due.isEmpty()) {
            log.info("Member imports: {} expired, credentials deleted for {}", expired, due.size());
        }
    }

    // ---------------------------------------------------------------- helpers

    private MemberImport find(long id) {
        return imports.findByIdAndOrganisationId(id, lookup.organisationId())
                .orElseThrow(() -> new NotFoundException("Import", id));
    }

    private MemberImport lockedImport(long id, TenantContext ctx) {
        return imports.findForUpdate(id, ctx.organisationId()).orElseThrow(() -> new NotFoundException("Import", id));
    }

    private ImportView view(MemberImport imp) {
        return views(List.of(imp)).get(0);
    }

    /** Creator names for a page of imports in one query. */
    private List<ImportView> views(List<MemberImport> list) {
        Map<Long, String> names = users.findAllById(list.stream().map(MemberImport::getCreatedBy).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(User::getUserId, MemberImportService::displayName));
        return list.stream().map(i -> ImportView.from(i, names.get(i.getCreatedBy()))).toList();
    }

    private static String displayName(User u) {
        String full = ((u.getFirstName() == null ? "" : u.getFirstName()) + " " + (u.getLastName() == null ? "" : u.getLastName())).trim();
        return full.isEmpty() ? u.getUsername() : full;
    }

    private static void setCounts(MemberImport imp, List<MemberImportValidator.Result> results) {
        int valid = 0, existing = 0, error = 0;
        for (MemberImportValidator.Result r : results) {
            switch (r.outcome()) {
                case VALID -> valid++;
                case EXISTING_USER -> existing++;
                case ERROR -> error++;
            }
        }
        imp.setValidRows(valid);
        imp.setExistingUserRows(existing);
        imp.setErrorRows(error);
    }

    private void applyResult(MemberImportRow row, MemberImportValidator.Result res) {
        row.setOutcome(res.outcome());
        row.setErrors(res.errors().isEmpty() ? null : toJson(res.errors()));
        row.setGeneratedUsername(res.generatedUsername());
    }

    private ImportRowView rowView(MemberImportRow r) {
        Map<String, String> c = fromJson(r.getPayload());
        String username = c.get(ImportColumns.USERNAME);
        if (username == null || username.isEmpty()) username = r.getGeneratedUsername();
        return new ImportRowView(r.getId(), r.getRowNo(), r.getOutcome(), r.getResult(),
                c.get(ImportColumns.ROLE), c.get(ImportColumns.FIRST_NAME), c.get(ImportColumns.LAST_NAME),
                c.get(ImportColumns.EMAIL), username, c.get(ImportColumns.DEPARTMENTS),
                c.get(ImportColumns.REGISTRATION_NO), c.get(ImportColumns.PHONE), fromJson(r.getErrors()));
    }

    private static String errorsText(Map<String, String> errors) {
        return errors.entrySet().stream().map(e -> e.getKey() + ": " + e.getValue()).collect(Collectors.joining("; "));
    }

    private static String cleanFileName(String name) {
        if (name == null || name.isBlank()) return null;
        String n = name.replace("\\", "/");
        n = n.substring(n.lastIndexOf('/') + 1).replaceAll("[\\p{Cntrl}]", "").trim();
        return n.isEmpty() ? null : n.length() > 255 ? n.substring(0, 255) : n;
    }

    private String toJson(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not store the import row");
        }
    }

    private Map<String, String> fromJson(String text) {
        if (text == null || text.isBlank()) return Map.of();
        try {
            return json.readValue(text, new TypeReference<LinkedHashMap<String, String>>() { });
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Stored import row is damaged");
        }
    }

    // ---------------------------------------------------------------- database lookups for the validator

    /** Loads everything the validator needs for a set of rows in a handful of queries (no query per row, except generated usernames). */
    private final class DbLookups implements MemberImportValidator.Lookups {
        private final Map<String, Department> departmentsByName = new HashMap<>();
        private final Map<String, ExistingUser> usersByEmail = new HashMap<>();
        private final Set<String> registrationNos = new HashSet<>();
        private final Set<String> takenUsernames = new HashSet<>();
        private final Set<String> freeUsernames = new HashSet<>();

        DbLookups(long orgId, List<RawRow> raw) {
            for (Department d : departments.findByOrganisationId(orgId)) {
                departmentsByName.put(d.getName().toLowerCase(Locale.ROOT), d);
            }
            Set<String> emailKeys = new LinkedHashSet<>(), regKeys = new LinkedHashSet<>(), nameKeys = new LinkedHashSet<>();
            for (RawRow r : raw) {
                String email = r.get(ImportColumns.EMAIL);
                if (!email.isEmpty()) emailKeys.add(email.toLowerCase(Locale.ROOT));
                String reg = r.get(ImportColumns.REGISTRATION_NO);
                if (!reg.isEmpty()) regKeys.add(reg.toLowerCase(Locale.ROOT));
                String name = r.get(ImportColumns.USERNAME);
                if (!name.isEmpty()) nameKeys.add(name);
            }
            if (!emailKeys.isEmpty()) {
                List<User> found = users.findByEmailIn(emailKeys);
                Map<Long, Set<MembershipRole>> roles = new HashMap<>();
                if (!found.isEmpty()) {
                    for (Object[] row : memberships.findRolesOfUsers(orgId, found.stream().map(User::getUserId).toList())) {
                        roles.computeIfAbsent((Long) row[0], k -> java.util.EnumSet.noneOf(MembershipRole.class)).add((MembershipRole) row[1]);
                    }
                }
                for (User u : found) {
                    usersByEmail.put(u.getEmail().toLowerCase(Locale.ROOT), new ExistingUser(u.getUserId(), u.getUsername(),
                            MembershipService.isPlatformAdmin(u), roles.getOrDefault(u.getUserId(), Set.of())));
                }
            }
            if (!regKeys.isEmpty()) registrationNos.addAll(memberships.findRegistrationNos(orgId, regKeys));
            if (!nameKeys.isEmpty()) {
                takenUsernames.addAll(users.findExistingUsernames(nameKeys));
                for (String n : nameKeys) if (!takenUsernames.contains(n)) freeUsernames.add(n);
            }
        }

        @Override
        public Department department(String lowerName) {
            return departmentsByName.get(lowerName);
        }

        @Override
        public ExistingUser userByEmail(String lowerEmail) {
            return usersByEmail.get(lowerEmail);
        }

        @Override
        public boolean usernameTaken(String username) {
            if (takenUsernames.contains(username)) return true;
            if (freeUsernames.contains(username)) return false;
            boolean taken = users.existsByUsername(username);
            (taken ? takenUsernames : freeUsernames).add(username);
            return taken;
        }

        @Override
        public boolean registrationNoTaken(String lowerRegistrationNo) {
            return registrationNos.contains(lowerRegistrationNo);
        }
    }
}
