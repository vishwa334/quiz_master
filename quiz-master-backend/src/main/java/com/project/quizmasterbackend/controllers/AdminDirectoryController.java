package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.services.AdminDirectoryService;
import com.project.quizmasterbackend.support.CursorPaging;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Platform admin, read only: departments, teachers and students of all colleges. Cursor lists, newest first. */
@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasAuthority('ADMIN')")
public class AdminDirectoryController {

    private final AdminDirectoryService directory;

    public AdminDirectoryController(AdminDirectoryService directory) {
        this.directory = directory;
    }

    @GetMapping("/departments")
    public CursorPage<AdminDirectoryService.DepartmentRow> departments(@RequestParam(required = false) Long organisationId,
                                                                       @RequestParam(required = false) String q,
                                                                       @RequestParam(required = false) Long cursor,
                                                                       @RequestParam(required = false) Integer limit) {
        return directory.departments(organisationId, q, cursor, CursorPaging.limit(limit));
    }

    @GetMapping("/teachers")
    public CursorPage<AdminDirectoryService.PersonRow> teachers(@RequestParam(required = false) Long organisationId,
                                                                @RequestParam(required = false) Long departmentId,
                                                                @RequestParam(required = false) String q,
                                                                @RequestParam(required = false) String status,
                                                                @RequestParam(required = false) Long cursor,
                                                                @RequestParam(required = false) Integer limit) {
        return directory.people("TEACHER", organisationId, departmentId, q, status, cursor, CursorPaging.limit(limit));
    }

    @GetMapping("/students")
    public CursorPage<AdminDirectoryService.PersonRow> students(@RequestParam(required = false) Long organisationId,
                                                                @RequestParam(required = false) Long departmentId,
                                                                @RequestParam(required = false) String q,
                                                                @RequestParam(required = false) String status,
                                                                @RequestParam(required = false) Long cursor,
                                                                @RequestParam(required = false) Integer limit) {
        return directory.people("STUDENT", organisationId, departmentId, q, status, cursor, CursorPaging.limit(limit));
    }
}
