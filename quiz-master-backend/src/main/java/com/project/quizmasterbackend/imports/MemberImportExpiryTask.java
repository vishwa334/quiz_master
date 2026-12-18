package com.project.quizmasterbackend.imports;

import com.project.quizmasterbackend.email.HourlyTask;
import com.project.quizmasterbackend.services.MemberImportService;
import org.springframework.stereotype.Component;

/** Hourly clean-up: previewed imports older than 24 h become EXPIRED and one-time credentials older than 24 h are deleted. */
@Component
public class MemberImportExpiryTask implements HourlyTask {

    private final MemberImportService service;

    public MemberImportExpiryTask(MemberImportService service) {
        this.service = service;
    }

    @Override
    public String name() {
        return "member-import-expiry";
    }

    @Override
    public void run() {
        service.expireDue();
    }
}
