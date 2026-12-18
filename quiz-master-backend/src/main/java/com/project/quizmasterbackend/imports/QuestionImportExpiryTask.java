package com.project.quizmasterbackend.imports;

import com.project.quizmasterbackend.email.HourlyTask;
import com.project.quizmasterbackend.services.QuestionImportService;
import org.springframework.stereotype.Component;

/** Hourly clean-up: previewed question imports older than 24 h become EXPIRED. */
@Component
public class QuestionImportExpiryTask implements HourlyTask {

    private final QuestionImportService service;

    public QuestionImportExpiryTask(QuestionImportService service) {
        this.service = service;
    }

    @Override
    public String name() {
        return "question-import-expiry";
    }

    @Override
    public void run() {
        service.expireDue();
    }
}
