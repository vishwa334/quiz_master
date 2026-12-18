package com.project.quizmasterbackend.services;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.dto.QuestionImportRowView;
import com.project.quizmasterbackend.dto.QuestionImportView;
import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.imports.CsvImportParser;
import com.project.quizmasterbackend.imports.CsvImportParser.RawRow;
import com.project.quizmasterbackend.imports.CsvWriter;
import com.project.quizmasterbackend.imports.QuestionCsv;
import com.project.quizmasterbackend.models.AuditAction;
import com.project.quizmasterbackend.models.Category;
import com.project.quizmasterbackend.models.CategoryStatus;
import com.project.quizmasterbackend.models.ImportRowOutcome;
import com.project.quizmasterbackend.models.ImportRowResult;
import com.project.quizmasterbackend.models.ImportStatus;
import com.project.quizmasterbackend.models.Question;
import com.project.quizmasterbackend.models.QuestionImport;
import com.project.quizmasterbackend.models.QuestionImportRow;
import com.project.quizmasterbackend.models.QuestionStatus;
import com.project.quizmasterbackend.models.QuestionType;
import com.project.quizmasterbackend.repository.CategoryRepository;
import com.project.quizmasterbackend.repository.QuestionImportRepository;
import com.project.quizmasterbackend.repository.QuestionImportRowRepository;
import com.project.quizmasterbackend.repository.QuestionRepository;
import com.project.quizmasterbackend.support.CursorPaging;
import com.project.quizmasterbackend.support.SpecSupport;
import com.project.quizmasterbackend.tenant.QuizActor;
import com.project.quizmasterbackend.tenant.QuizActors;
import jakarta.persistence.criteria.Predicate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Question CSV import and export for the caller's organisation, in the same two steps as the member import: upload and
 * preview (nothing is created), then commit (all valid rows in one transaction), or cancel. Up to 1,000 rows and 1 MB. A
 * previewed import can be committed for 24 hours. Export writes the bank in the same format, with spreadsheet formulas neutralised.
 */
@Service
public class QuestionImportService {

    private static final Logger log = LoggerFactory.getLogger(QuestionImportService.class);
    static final Duration WINDOW = Duration.ofHours(24);
    static final int MAX_EXPORT_ROWS = 10_000;
    private static final int EXPORT_BATCH = 500;

    private final QuestionImportRepository imports;
    private final QuestionImportRowRepository rows;
    private final QuestionRepository questions;
    private final CategoryRepository categories;
    private final QuestionBankService bank;
    private final AuditService audit;
    private final QuizActors actors;
    private final CatalogViews views;
    private final ObjectMapper json;

    public QuestionImportService(QuestionImportRepository imports, QuestionImportRowRepository rows, QuestionRepository questions,
                                 CategoryRepository categories, QuestionBankService bank, AuditService audit, QuizActors actors,
                                 CatalogViews views, ObjectMapper json) {
        this.imports = imports;
        this.rows = rows;
        this.questions = questions;
        this.categories = categories;
        this.bank = bank;
        this.audit = audit;
        this.actors = actors;
        this.views = views;
        this.json = json;
    }

    // ---------------------------------------------------------------- template and export

    public byte[] template() {
        CsvWriter w = new CsvWriter().row(QuestionCsv.header());
        w.row("SINGLE_CHOICE", "Which planet is known as the Red Planet?", "Venus", "Mars", "Jupiter", "Saturn", "", "", "", "", "", "",
                "2", "", "5", "0", "Mars looks red because of iron oxide.", "");
        w.row("MULTIPLE_CHOICE", "Which of these are prime numbers?", "2", "4", "5", "9", "", "", "", "", "", "",
                "1;3", "", "5", "1", "", "");
        w.row("TRUE_FALSE", "The Sun is a star.", "", "", "", "", "", "", "", "", "", "", "true", "", "2", "0", "", "");
        w.row("SHORT_ANSWER", "Capital of France?", "", "", "", "", "", "", "", "", "", "", "", "Paris|paris", "3", "0", "", "");
        return w.bytes();
    }

    /** The bank in import format, newest first, at most 10,000 questions (use the filters for more). */
    @Transactional(readOnly = true)
    public byte[] export(QuestionType type, Long categoryId, String q, boolean mine, QuestionStatus status) {
        QuizActor actor = actors.current();
        List<Long> categoryIds = categoryId == null ? null : categories.findIdWithChildren(categoryId);
        Specification<Question> spec = (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            p.add(cb.equal(root.get("ownerOrganisationId"), actor.organisationId()));
            p.add(cb.equal(root.get("status"), status == null ? QuestionStatus.ACTIVE : status));
            if (type != null) p.add(cb.equal(root.get("type"), type));
            if (categoryIds != null) p.add(categoryIds.isEmpty() ? cb.disjunction() : root.get("categoryId").in(categoryIds));
            if (mine) p.add(actor.author() == null ? cb.disjunction() : cb.equal(root.get("createdBy"), actor.author()));
            if (SpecSupport.hasText(q)) p.add(SpecSupport.containsIgnoreCase(cb, root.get("content"), SpecSupport.containsPattern(q)));
            return cb.and(p.toArray(new Predicate[0]));
        };
        Map<Long, String> titles = categories.findAllOrdered(true).stream().collect(Collectors.toMap(Category::getCatId, Category::getTitle));
        CsvWriter w = new CsvWriter().row(QuestionCsv.header());
        Long cursor = null;
        int written = 0;
        while (written < MAX_EXPORT_ROWS) {
            List<Question> batch = CursorPaging.fetch(questions, spec, "quesId", cursor, EXPORT_BATCH);
            boolean more = batch.size() > EXPORT_BATCH;
            List<Question> page = more ? batch.subList(0, EXPORT_BATCH) : batch;
            for (Question question : page) {
                w.row(QuestionCsv.row(question, question.getCategoryId() == null ? "" : titles.get(question.getCategoryId())));
                written++;
            }
            if (!more) break;
            cursor = page.get(page.size() - 1).getQuesId();
        }
        return w.bytesWithBom();
    }

    // ---------------------------------------------------------------- preview

    @Transactional
    public QuestionImportView preview(String fileName, byte[] content) {
        QuizActor actor = actors.current();
        List<RawRow> raw = CsvImportParser.parse(content, QuestionCsv.SPEC);
        CategoryLookup lookup = new CategoryLookup();

        QuestionImport imp = new QuestionImport();
        imp.setOrganisationId(actor.organisationId());
        imp.setCreatedBy(actor.author() == null ? 0 : actor.author());
        imp.setFileName(cleanFileName(fileName));
        imp.setExpiresAt(Instant.now().plus(WINDOW));
        imp.setTotalRows(raw.size());

        List<QuestionImportRow> toSave = new ArrayList<>(raw.size());
        int valid = 0;
        for (RawRow r : raw) {
            QuestionCsv.Parsed p = QuestionCsv.parse(r, lookup::idOf);
            QuestionImportRow row = new QuestionImportRow();
            row.setRowNo(r.rowNo());
            row.setOutcome(p.ok() ? ImportRowOutcome.VALID : ImportRowOutcome.ERROR);
            row.setErrors(p.ok() ? null : toJson(p.errors()));
            row.setPayload(toJson(r.cells()));
            if (p.ok()) valid++;
            toSave.add(row);
        }
        imp.setValidRows(valid);
        imp.setErrorRows(raw.size() - valid);
        imports.save(imp);
        toSave.forEach(r -> r.setImportId(imp.getId()));
        rows.saveAll(toSave);
        return view(imp);
    }

    // ---------------------------------------------------------------- read

    @Transactional(readOnly = true)
    public QuestionImportView get(long id) {
        return view(find(actors.current(), id));
    }

    @Transactional(readOnly = true)
    public CursorPage<QuestionImportView> list(Long cursor, int limit) {
        QuizActor actor = actors.current();
        Specification<QuestionImport> spec = (root, query, cb) -> cb.equal(root.get("organisationId"), actor.organisationId());
        List<QuestionImport> fetched = CursorPaging.fetch(imports, spec, cursor, limit);
        return CursorPaging.page(fetched, limit, QuestionImport::getId, this::views);
    }

    @Transactional(readOnly = true)
    public CursorPage<QuestionImportRowView> rows(long id, ImportRowOutcome outcome, Long cursor, int limit) {
        find(actors.current(), id);
        long after = cursor == null ? 0 : cursor;
        PageRequest page = PageRequest.of(0, limit + 1);
        List<QuestionImportRow> fetched = outcome == null ? rows.pageAfter(id, after, page) : rows.pageAfterWithOutcome(id, outcome, after, page);
        boolean more = fetched.size() > limit;
        List<QuestionImportRow> pageRows = more ? fetched.subList(0, limit) : fetched;
        return new CursorPage<>(pageRows.stream().map(this::rowView).toList(), more ? pageRows.get(pageRows.size() - 1).getId() : null);
    }

    /** The rows with errors, in import format plus an "errors" column, ready to correct and upload again. */
    @Transactional(readOnly = true)
    public byte[] errorsCsv(long id) {
        find(actors.current(), id);
        List<String> header = new ArrayList<>(QuestionCsv.ALL);
        header.add("errors");
        CsvWriter w = new CsvWriter().row(header);
        for (QuestionImportRow r : rows.findByImportIdAndOutcomeOrderByRowNo(id, ImportRowOutcome.ERROR)) {
            Map<String, String> cells = fromJson(r.getPayload());
            List<String> line = new ArrayList<>();
            for (String c : QuestionCsv.ALL) line.add(cells.getOrDefault(c, ""));
            line.add(fromJson(r.getErrors()).entrySet().stream().map(e -> e.getKey() + ": " + e.getValue()).collect(Collectors.joining("; ")));
            w.row(line);
        }
        return w.bytesWithBom();
    }

    // ---------------------------------------------------------------- cancel and commit

    @Transactional
    public QuestionImportView cancel(long id) {
        QuizActor actor = actors.current();
        QuestionImport imp = locked(actor, id);
        imp.moveTo(ImportStatus.CANCELLED);
        audit.record(actor.author(), actor.organisationId(), AuditAction.QUESTION_IMPORT_CANCELLED, "QUESTION_IMPORT", id, "rows=" + imp.getTotalRows());
        return view(imp);
    }

    /**
     * Creates the questions of the VALID rows in ONE transaction. Rows are read and validated again first; a row that
     * became invalid since the preview (for example its category was archived) is marked ERROR and skipped.
     */
    @Transactional
    public QuestionImportView commit(long id) {
        QuizActor actor = actors.current();
        QuestionImport imp = locked(actor, id);
        imp.getStatus().requireMoveTo(ImportStatus.IMPORTED);
        Instant now = Instant.now();
        imp.requireNotPastExpiry(now);

        CategoryLookup lookup = new CategoryLookup();
        List<QuestionImportRow> all = rows.findByImportIdOrderByRowNo(id);
        int created = 0;
        for (QuestionImportRow row : all) {
            if (row.getOutcome() != ImportRowOutcome.VALID) {
                row.setResult(ImportRowResult.SKIPPED);
                continue;
            }
            QuestionCsv.Parsed p = QuestionCsv.parse(new RawRow(row.getRowNo(), fromJson(row.getPayload()), false), lookup::idOf);
            if (!p.ok()) {
                row.setOutcome(ImportRowOutcome.ERROR);
                row.setErrors(toJson(p.errors()));
                row.setResult(ImportRowResult.SKIPPED);
                continue;
            }
            bank.createInBank(actor, p.draft(), "import=" + id + ", row=" + row.getRowNo());
            row.setResult(ImportRowResult.CREATED);
            created++;
        }
        rows.saveAll(all);
        imp.setCreatedCount(created);
        imp.setSkippedCount(all.size() - created);
        imp.setValidRows(created);
        imp.setErrorRows(all.size() - created);
        imp.moveTo(ImportStatus.IMPORTED);
        imp.setCommittedAt(now);
        imp.setCommittedBy(actor.author());
        imports.save(imp);
        audit.record(actor.author(), actor.organisationId(), AuditAction.QUESTIONS_IMPORTED, "QUESTION_IMPORT", id,
                "created=" + created + ", skipped=" + (all.size() - created));
        return view(imp);
    }

    /** Hourly: PREVIEWED imports older than 24 h become EXPIRED. */
    @Transactional
    public void expireDue() {
        int expired = imports.expirePreviewed(Instant.now());
        if (expired > 0) log.info("Question imports: {} expired", expired);
    }

    // ---------------------------------------------------------------- helpers

    private QuestionImport find(QuizActor actor, long id) {
        return imports.findByIdAndOrganisationId(id, actor.organisationId()).orElseThrow(() -> new NotFoundException("Import", id));
    }

    /** The import with a row lock; only its uploader or a manager may commit or cancel it. */
    private QuestionImport locked(QuizActor actor, long id) {
        QuestionImport imp = imports.findForUpdate(id, actor.organisationId()).orElseThrow(() -> new NotFoundException("Import", id));
        if (!actor.canEdit(imp.getCreatedBy())) throw new AccessDeniedException("Only the uploader or an admin can do this");
        return imp;
    }

    private QuestionImportView view(QuestionImport imp) {
        return views(List.of(imp)).get(0);
    }

    private List<QuestionImportView> views(List<QuestionImport> list) {
        Map<Long, String> names = this.views.userNames(list.stream().map(QuestionImport::getCreatedBy).toList());
        return list.stream().map(i -> QuestionImportView.from(i, names.get(i.getCreatedBy()))).toList();
    }

    private QuestionImportRowView rowView(QuestionImportRow r) {
        return new QuestionImportRowView(r.getId(), r.getRowNo(), r.getOutcome(), r.getResult(), fromJson(r.getPayload()), fromJson(r.getErrors()));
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

    /** ACTIVE categories by title, slug and "subject/subcategory" path (lower case), loaded once per upload or commit. */
    private final class CategoryLookup {
        private final Map<String, Long> byKey = new HashMap<>();

        CategoryLookup() {
            List<Category> all = categories.findAllOrdered(false);
            Map<Long, Category> byId = all.stream().collect(Collectors.toMap(Category::getCatId, c -> c));
            for (Category c : all) {
                if (c.getStatus() != CategoryStatus.ACTIVE) continue;
                byKey.putIfAbsent(key(c.getTitle()), c.getCatId());
                byKey.putIfAbsent(key(c.getSlug()), c.getCatId());
                Category parent = c.getParentId() == null ? null : byId.get(c.getParentId());
                if (parent != null) {
                    byKey.put(key(parent.getTitle() + "/" + c.getTitle()), c.getCatId());
                    byKey.put(key(parent.getSlug() + "/" + c.getSlug()), c.getCatId());
                }
            }
        }

        Long idOf(String cell) {
            return byKey.get(key(cell));
        }

        private static String key(String s) {
            return s.trim().toLowerCase(Locale.ROOT).replaceAll("\\s*/\\s*", "/");
        }
    }
}
