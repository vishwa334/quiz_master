package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.dto.GradeScaleRequest;
import com.project.quizmasterbackend.dto.GradeScaleView;
import com.project.quizmasterbackend.services.GradeScaleService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Grade scales. /api/org/grade-scale is the caller's own organisation (college admin, creator, or the platform admin for the
 * platform's quizzes); DELETE puts the platform default back. /api/admin/grade-scale/default is the platform default (platform admin).
 */
@RestController
public class GradeScaleController {

    private static final String MANAGER = "hasAnyAuthority('ADMIN','ORG_COLLEGE_ADMIN','ORG_CREATOR')";

    private final GradeScaleService scales;

    public GradeScaleController(GradeScaleService scales) {
        this.scales = scales;
    }

    @GetMapping("/api/org/grade-scale")
    @PreAuthorize(MANAGER)
    public GradeScaleView mine() {
        return scales.mine();
    }

    @PutMapping("/api/org/grade-scale")
    @PreAuthorize(MANAGER)
    public GradeScaleView update(@RequestBody GradeScaleRequest request) {
        return scales.update(request);
    }

    @DeleteMapping("/api/org/grade-scale")
    @PreAuthorize(MANAGER)
    public GradeScaleView reset() {
        return scales.reset();
    }

    @GetMapping("/api/admin/grade-scale/default")
    @PreAuthorize("hasAuthority('ADMIN')")
    public GradeScaleView platformDefault() {
        return scales.platformDefault();
    }

    @PutMapping("/api/admin/grade-scale/default")
    @PreAuthorize("hasAuthority('ADMIN')")
    public GradeScaleView updateDefault(@RequestBody GradeScaleRequest request) {
        return scales.updateDefault(request);
    }
}
