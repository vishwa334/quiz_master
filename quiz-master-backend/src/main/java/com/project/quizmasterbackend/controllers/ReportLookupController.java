package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.reports.ReportLookups;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The pick lists of the report filters: GET /api/reports/lookups/{organisations|departments|teachers|quizzes|students}?q=&amp;cursor=&amp;limit=.
 * Every list is scoped like the reports of the caller (see {@link ReportLookups}); {@code limit} is at most 20; searching for a person (teachers,
 * students) needs at least two characters in {@code q}. The optional {@code organisationId} narrows a list to one college (a person bound to one
 * college can only name their own). The answer is { items: [{ id, label, detail }], nextCursor }; pass nextCursor back as {@code cursor}.
 */
@RestController
@RequestMapping("/api/reports/lookups")
public class ReportLookupController {

    private final ReportLookups lookups;

    public ReportLookupController(ReportLookups lookups) {
        this.lookups = lookups;
    }

    @GetMapping("/organisations")
    public ResponseEntity<CursorPage<ReportLookups.Item>> organisations(@RequestParam(required = false) String q, @RequestParam(required = false) Long cursor,
                                                                        @RequestParam(required = false) Integer limit) {
        return noStore(lookups.organisations(q, cursor, limit));
    }

    @GetMapping("/departments")
    public ResponseEntity<CursorPage<ReportLookups.Item>> departments(@RequestParam(required = false) String q, @RequestParam(required = false) Long organisationId,
                                                                      @RequestParam(required = false) Long cursor, @RequestParam(required = false) Integer limit) {
        return noStore(lookups.departments(q, organisationId, cursor, limit));
    }

    @GetMapping("/teachers")
    public ResponseEntity<CursorPage<ReportLookups.Item>> teachers(@RequestParam(required = false) String q, @RequestParam(required = false) Long organisationId,
                                                                   @RequestParam(required = false) Long cursor, @RequestParam(required = false) Integer limit) {
        return noStore(lookups.teachers(q, organisationId, cursor, limit));
    }

    @GetMapping("/quizzes")
    public ResponseEntity<CursorPage<ReportLookups.Item>> quizzes(@RequestParam(required = false) String q, @RequestParam(required = false) Long organisationId,
                                                                  @RequestParam(required = false) Long cursor, @RequestParam(required = false) Integer limit) {
        return noStore(lookups.quizzes(q, organisationId, cursor, limit));
    }

    @GetMapping("/students")
    public ResponseEntity<CursorPage<ReportLookups.Item>> students(@RequestParam(required = false) String q, @RequestParam(required = false) Long organisationId,
                                                                   @RequestParam(required = false) Long cursor, @RequestParam(required = false) Integer limit) {
        return noStore(lookups.students(q, organisationId, cursor, limit));
    }

    /** People's names are in these answers: never cached. */
    private static <T> ResponseEntity<T> noStore(T body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }
}
