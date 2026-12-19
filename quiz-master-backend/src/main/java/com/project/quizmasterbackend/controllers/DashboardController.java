package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.reports.Dashboard;
import com.project.quizmasterbackend.reports.DashboardService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Dashboards. GET /api/dashboards lists the ones the caller may open; GET /api/dashboards/{platform|college|teacher|creator|student} gives the
 * numbers of the caller's own scope for the last {@code days} days (default 30). Numbers are live but kept for about 5 minutes;
 * {@code refresh=true} works them out again (limited per person).
 */
@RestController
@RequestMapping("/api/dashboards")
public class DashboardController {

    private final DashboardService dashboards;

    public DashboardController(DashboardService dashboards) {
        this.dashboards = dashboards;
    }

    @GetMapping
    public List<DashboardService.Available> available() {
        return dashboards.available();
    }

    @GetMapping("/{type}")
    public ResponseEntity<Dashboard> get(@PathVariable String type, @RequestParam(required = false) Integer days,
                                         @RequestParam(required = false, defaultValue = "false") boolean refresh) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(dashboards.get(type, days, refresh));
    }
}
