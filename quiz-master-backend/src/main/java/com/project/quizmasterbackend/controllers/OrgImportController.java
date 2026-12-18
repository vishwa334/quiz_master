package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.dto.BulkMembersRequest;
import com.project.quizmasterbackend.dto.BulkMembersResponse;
import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.dto.ImportRowView;
import com.project.quizmasterbackend.dto.ImportView;
import com.project.quizmasterbackend.exceptions.FieldValidationException;
import com.project.quizmasterbackend.imports.CsvImportParser;
import com.project.quizmasterbackend.models.ImportRowOutcome;
import com.project.quizmasterbackend.services.MemberImportService;
import com.project.quizmasterbackend.services.MembershipService;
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
 * Bulk member management of the caller's own college (college admin only): CSV import with preview, commit and a
 * one-time credentials download, and bulk membership actions. The organisation comes from the token; an import of
 * another college is a 404.
 */
@RestController
@RequestMapping("/api/org")
public class OrgImportController {

    private static final String COLLEGE_ADMIN = "hasAuthority('ORG_COLLEGE_ADMIN')";

    private final MemberImportService imports;
    private final MembershipService members;

    public OrgImportController(MemberImportService imports, MembershipService members) {
        this.imports = imports;
        this.members = members;
    }

    @GetMapping("/imports/template")
    @PreAuthorize(COLLEGE_ADMIN)
    public ResponseEntity<byte[]> template() {
        return CsvResponses.csv(imports.template(), "member-import-template.csv");
    }

    @PostMapping(value = "/imports", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(COLLEGE_ADMIN)
    public ImportView upload(@RequestPart("file") MultipartFile file) throws IOException {
        if (file.isEmpty()) throw new FieldValidationException("file", "The file is empty");
        if (file.getSize() > CsvImportParser.MAX_BYTES) throw new FieldValidationException("file", "The file must be 1 MB or smaller");
        return imports.preview(file.getOriginalFilename(), file.getBytes());
    }

    @GetMapping("/imports")
    @PreAuthorize(COLLEGE_ADMIN)
    public CursorPage<ImportView> list(@RequestParam(required = false) Long cursor,
                                       @RequestParam(required = false) Integer limit) {
        return imports.list(cursor, CursorPaging.limit(limit));
    }

    @GetMapping("/imports/{id}")
    @PreAuthorize(COLLEGE_ADMIN)
    public ImportView get(@PathVariable long id) {
        return imports.get(id);
    }

    @GetMapping("/imports/{id}/rows")
    @PreAuthorize(COLLEGE_ADMIN)
    public CursorPage<ImportRowView> rows(@PathVariable long id,
                                          @RequestParam(required = false) ImportRowOutcome outcome,
                                          @RequestParam(required = false) Long cursor,
                                          @RequestParam(required = false) Integer limit) {
        return imports.rows(id, outcome, cursor, CursorPaging.limit(limit));
    }

    @GetMapping("/imports/{id}/errors.csv")
    @PreAuthorize(COLLEGE_ADMIN)
    public ResponseEntity<byte[]> errorsCsv(@PathVariable long id) {
        return CsvResponses.csv(imports.errorsCsv(id), "import-" + id + "-errors.csv");
    }

    @PostMapping("/imports/{id}/commit")
    @PreAuthorize(COLLEGE_ADMIN)
    public ImportView commit(@PathVariable long id) {
        return imports.commit(id);
    }

    @PostMapping("/imports/{id}/cancel")
    @PreAuthorize(COLLEGE_ADMIN)
    public ImportView cancel(@PathVariable long id) {
        return imports.cancel(id);
    }

    /** One time only: a second call is 410 CREDENTIALS_ALREADY_DOWNLOADED, after 24 h 410 CREDENTIALS_EXPIRED. */
    @GetMapping("/imports/{id}/credentials.csv")
    @PreAuthorize(COLLEGE_ADMIN)
    public ResponseEntity<byte[]> credentials(@PathVariable long id) {
        return CsvResponses.csv(imports.downloadCredentials(id), "import-" + id + "-credentials.csv");
    }

    @PostMapping("/members/bulk")
    @PreAuthorize(COLLEGE_ADMIN)
    public BulkMembersResponse bulk(@Valid @RequestBody BulkMembersRequest request) {
        return BulkMembersResponse.of(members.bulk(request.action(), request.membershipIds(), request.reason()));
    }
}
