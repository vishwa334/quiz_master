package com.project.quizmasterbackend.dto;

import java.util.List;

public record EmailDetailView(EmailView email, List<EmailAttemptView> attempts) {
}
