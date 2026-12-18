package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.dto.QuestionImportRowView;
import com.project.quizmasterbackend.dto.QuestionImportView;
import com.project.quizmasterbackend.dto.QuestionRequest;
import com.project.quizmasterbackend.dto.QuestionView;
import com.project.quizmasterbackend.exceptions.FieldValidationException;
import com.project.quizmasterbackend.imports.CsvImportParser;
import com.project.quizmasterbackend.models.ImportRowOutcome;
import com.project.quizmasterbackend.models.QuestionStatus;
import com.project.quizmasterbackend.models.QuestionType;
import com.project.quizmasterbackend.services.QuestionBankService;
import com.project.quizmasterbackend.services.QuestionImportService;
import com.project.quizmasterbackend.support.CsvResponses;
import com.project.quizmasterbackend.support.CursorPaging;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

/**
 * The question bank of the caller's own organisation (a college shares one bank between its teachers and admins; a creator
 * and the platform have their own), with CSV import (preview, then commit) and export.
 */
@RestController
@RequestMapping("/api/org/questions")
@PreAuthorize(OrgQuizController.STAFF)
public class OrgQuestionController {

    private final QuestionBankService bank;
    private final QuestionImportService imports;

    public OrgQuestionController(QuestionBankService bank, QuestionImportService imports) {
        this.bank = bank;
        this.imports = imports;
    }

    @GetMapping
    public CursorPage<QuestionView> list(@RequestParam(required = false) QuestionType type,
                                         @RequestParam(required = false) Long categoryId,
                                         @RequestParam(required = false) String q,
                                         @RequestParam(required = false, defaultValue = "false") boolean mine,
                                         @RequestParam(required = false) QuestionStatus status,
                                         @RequestParam(required = false) Long cursor,
                                         @RequestParam(required = false) Integer limit) {
        return bank.list(type, categoryId, q, mine, status, cursor, CursorPaging.limit(limit));
    }

    @PostMapping
    public QuestionView create(@Valid @RequestBody QuestionRequest request) {
        return bank.create(request);
    }

    @GetMapping("/{id}")
    public QuestionView get(@PathVariable long id) {
        return bank.get(id);
    }

    @PutMapping("/{id}")
    public QuestionView update(@PathVariable long id, @Valid @RequestBody QuestionRequest request) {
        return bank.update(id, request);
    }

    @PostMapping("/{id}/archive")
    public QuestionView archive(@PathVariable long id) {
        return bank.archive(id);
    }

    @PostMapping("/{id}/duplicate")
    public QuestionView duplicate(@PathVariable long id) {
        return bank.duplicate(id);
    }

    // ---- CSV

    @GetMapping("/export.csv")
    public ResponseEntity<byte[]> export(@RequestParam(required = false) QuestionType type,
                                         @RequestParam(required = false) Long categoryId,
                                         @RequestParam(required = false) String q,
                                         @RequestParam(required = false, defaultValue = "false") boolean mine,
                                         @RequestParam(required = false) QuestionStatus status) {
        return CsvResponses.csv(imports.export(type, categoryId, q, mine, status), "questions.csv");
    }

    @GetMapping("/import/template")
    public ResponseEntity<byte[]> template() {
        return CsvResponses.csv(imports.template(), "question-import-template.csv");
    }

    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public QuestionImportView upload(@RequestPart("file") MultipartFile file) throws IOException {
        if (file.isEmpty()) throw new FieldValidationException("file", "The file is empty");
        if (file.getSize() > CsvImportParser.MAX_BYTES) throw new FieldValidationException("file", "The file must be 1 MB or smaller");
        return imports.preview(file.getOriginalFilename(), file.getBytes());
    }

    @GetMapping("/import")
    public CursorPage<QuestionImportView> listImports(@RequestParam(required = false) Long cursor,
                                                      @RequestParam(required = false) Integer limit) {
        return imports.list(cursor, CursorPaging.limit(limit));
    }

    @GetMapping("/import/{id}")
    public QuestionImportView getImport(@PathVariable long id) {
        return imports.get(id);
    }

    @GetMapping("/import/{id}/rows")
    public CursorPage<QuestionImportRowView> rows(@PathVariable long id,
                                                  @RequestParam(required = false) ImportRowOutcome outcome,
                                                  @RequestParam(required = false) Long cursor,
                                                  @RequestParam(required = false) Integer limit) {
        return imports.rows(id, outcome, cursor, CursorPaging.limit(limit));
    }

    @GetMapping("/import/{id}/errors.csv")
    public ResponseEntity<byte[]> errorsCsv(@PathVariable long id) {
        return CsvResponses.csv(imports.errorsCsv(id), "question-import-" + id + "-errors.csv");
    }

    @PostMapping("/import/{id}/commit")
    public QuestionImportView commit(@PathVariable long id) {
        return imports.commit(id);
    }

    @PostMapping("/import/{id}/cancel")
    public QuestionImportView cancel(@PathVariable long id) {
        return imports.cancel(id);
    }
}
