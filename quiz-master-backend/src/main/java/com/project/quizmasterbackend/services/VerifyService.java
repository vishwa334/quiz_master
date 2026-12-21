package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.dto.VerifyView;
import com.project.quizmasterbackend.exceptions.ApiException;
import com.project.quizmasterbackend.models.AttemptStatus;
import com.project.quizmasterbackend.models.Certificate;
import com.project.quizmasterbackend.models.CertificateStatus;
import com.project.quizmasterbackend.models.Organisation;
import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.models.QuizAttempt;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.repository.CertificateRepository;
import com.project.quizmasterbackend.repository.OrganisationRepository;
import com.project.quizmasterbackend.repository.QuizAttemptRepository;
import com.project.quizmasterbackend.repository.QuizRepository;
import com.project.quizmasterbackend.repository.UserRepository;
import com.project.quizmasterbackend.support.VerificationCodes;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Public check of a verification code. Shows only what is printed on the document anyway: kind, valid or revoked, the student's name,
 * the quiz, the issuer, the outcome and the date. An unknown, malformed or unpublished code is always the same 404.
 */
@Service
public class VerifyService {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.ROOT);

    private final QuizAttemptRepository attempts;
    private final CertificateRepository certificates;
    private final QuizRepository quizzes;
    private final OrganisationRepository organisations;
    private final UserRepository users;
    private final ResultCardService cards;

    public VerifyService(QuizAttemptRepository attempts, CertificateRepository certificates, QuizRepository quizzes,
                         OrganisationRepository organisations, UserRepository users, ResultCardService cards) {
        this.attempts = attempts;
        this.certificates = certificates;
        this.quizzes = quizzes;
        this.organisations = organisations;
        this.users = users;
        this.cards = cards;
    }

    @Transactional(readOnly = true)
    public VerifyView verify(String typed) {
        String code = VerificationCodes.normalise(typed);
        if (code == null) throw notFound();
        if (VerificationCodes.isCertificate(code)) {
            Certificate c = certificates.findByVerificationCode(code).orElseThrow(VerifyService::notFound);
            QuizAttempt a = attempts.findById(c.getAttemptId()).orElseThrow(VerifyService::notFound);
            return view("CERTIFICATE", c.getStatus() == CertificateStatus.REVOKED ? "REVOKED" : "VALID", a, c.getIssuedAt());
        }
        QuizAttempt a = attempts.findByVerificationCode(code).filter(x -> x.getStatus() == AttemptStatus.PUBLISHED).orElseThrow(VerifyService::notFound);
        return view("RESULT", "VALID", a, a.getPublishedAt());
    }

    private VerifyView view(String kind, String status, QuizAttempt a, Instant date) {
        Quiz quiz = quizzes.findById(a.getQuizId()).orElseThrow(VerifyService::notFound);
        Organisation owner = organisations.findById(a.getOrganisationId()).orElseThrow(VerifyService::notFound);
        User student = users.findById(a.getUserId()).orElseThrow(VerifyService::notFound);
        String result = a.getPassed() == null ? null : a.getPassed() ? "Pass" : "Fail";
        return new VerifyView(kind, status, ResultCardService.displayName(student), quiz.getTitle(), cards.ownerName(owner), result,
                quiz.isShowGrades() ? a.getGrade() : null, a.getPercentage(), date == null ? null : DATE.format(date.atZone(IST)));
    }

    /** One answer for every kind of miss, so the page never reveals why a code did not match. */
    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "No result or certificate matches this code.");
    }
}
