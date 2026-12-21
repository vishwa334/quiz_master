package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.dto.CertificateBulkView;
import com.project.quizmasterbackend.dto.CertificateView;
import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.email.EmailAttachmentRef;
import com.project.quizmasterbackend.email.EmailRequest;
import com.project.quizmasterbackend.email.EmailService;
import com.project.quizmasterbackend.email.MailAfterCommit;
import com.project.quizmasterbackend.exceptions.ApiException;
import com.project.quizmasterbackend.exceptions.FieldValidationException;
import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.models.AttemptStatus;
import com.project.quizmasterbackend.models.AuditAction;
import com.project.quizmasterbackend.models.Certificate;
import com.project.quizmasterbackend.models.CertificateStatus;
import com.project.quizmasterbackend.models.Organisation;
import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.models.QuizAttempt;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.pdf.CertificatePdf;
import com.project.quizmasterbackend.repository.CertificateRepository;
import com.project.quizmasterbackend.repository.OrganisationRepository;
import com.project.quizmasterbackend.repository.QuizAttemptRepository;
import com.project.quizmasterbackend.repository.QuizRepository;
import com.project.quizmasterbackend.repository.UserRepository;
import com.project.quizmasterbackend.services.AttemptStaffScope.Scope;
import com.project.quizmasterbackend.support.CursorPaging;
import com.project.quizmasterbackend.support.SpecSupport;
import com.project.quizmasterbackend.support.VerificationCodes;
import com.project.quizmasterbackend.tenant.TenantLookup;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Certificates: staff issue them by hand (single or several), only for PUBLISHED and passed attempts inside their scope; a student
 * sees and downloads their own; staff revoke with a reason (ISSUED to REVOKED, audited). Issuing queues one e-mail per certificate
 * (a repeat can never queue a second one). Anything outside the caller's scope is a 404.
 */
@Service
public class CertificateService {

    public static final int MAX_BULK = 500;

    private final CertificateRepository certificates;
    private final QuizAttemptRepository attempts;
    private final QuizRepository quizzes;
    private final OrganisationRepository organisations;
    private final UserRepository users;
    private final AttemptStaffScope scopes;
    private final AttemptReadAccess access;
    private final ResultCardService cards;
    private final AuditService audit;
    private final EmailService emails;
    private final MailAfterCommit mail;
    private final TenantLookup lookup;
    private final String publicBaseUrl;

    public CertificateService(CertificateRepository certificates, QuizAttemptRepository attempts, QuizRepository quizzes,
                              OrganisationRepository organisations, UserRepository users, AttemptStaffScope scopes, AttemptReadAccess access,
                              ResultCardService cards, AuditService audit, EmailService emails, MailAfterCommit mail, TenantLookup lookup,
                              @Value("${app.public-base-url:http://localhost:3000}") String publicBaseUrl) {
        this.certificates = certificates;
        this.attempts = attempts;
        this.quizzes = quizzes;
        this.organisations = organisations;
        this.users = users;
        this.scopes = scopes;
        this.access = access;
        this.cards = cards;
        this.audit = audit;
        this.mail = mail;
        this.emails = emails;
        this.lookup = lookup;
        this.publicBaseUrl = publicBaseUrl.replaceAll("/+$", "");
    }

    // ---------------------------------------------------------------- issue

    /** Issues a certificate for one attempt. 409 ATTEMPT_NOT_PUBLISHED, NOT_PASSED or ALREADY_ISSUED when it cannot be. */
    @Transactional
    public CertificateView issue(long attemptId) {
        Scope scope = scopes.current();
        if (!attempts.findBy(access.visibleById(scope, attemptId), q -> q.exists())) throw new NotFoundException("Attempt", attemptId);
        QuizAttempt a = attempts.lockById(attemptId).orElseThrow(() -> new NotFoundException("Attempt", attemptId));
        String reason = ineligible(a, certificates.findIssuedByAttemptIds(List.of(attemptId)).stream().findAny().isPresent());
        if (reason != null) throw refusal(reason);
        Quiz quiz = quizzes.findById(a.getQuizId()).orElseThrow(() -> new NotFoundException("Quiz", a.getQuizId()));
        Organisation owner = organisations.findById(a.getOrganisationId()).orElseThrow(() -> new NotFoundException("Organisation", a.getOrganisationId()));
        User student = users.findById(a.getUserId()).orElseThrow(() -> new NotFoundException("User", a.getUserId()));
        Certificate c = create(a, scope.actor().author(), freshCodes(1).iterator().next(), Instant.now());
        record(c, a, quiz, owner, student);
        return view(c, quiz, owner, ResultCardService.displayName(student), a.getPercentage(), a.getGrade(), true);
    }

    /** Issues certificates for the listed attempts of one quiz; the ones that cannot get one are skipped with the reason. */
    @Transactional
    public CertificateBulkView issueMany(long quizId, List<Long> attemptIds) {
        Scope scope = scopes.current();
        Quiz quiz = quizzes.findByQuizIdAndOwnerOrganisationId(quizId, scope.organisationId()).orElseThrow(() -> new NotFoundException("Quiz", quizId));
        if (attemptIds == null || attemptIds.isEmpty()) throw new FieldValidationException("attemptIds", "Choose at least one attempt");
        if (attemptIds.size() > MAX_BULK) throw new FieldValidationException("attemptIds", "Issue at most " + MAX_BULK + " certificates at a time");
        Set<Long> wanted = new LinkedHashSet<>(attemptIds);
        Specification<QuizAttempt> spec = Specification.<QuizAttempt>where(scopes.visible(scope))
                .and((root, query, cb) -> cb.and(cb.equal(root.get("quizId"), quizId), root.<Long>get("id").in(wanted)));
        Map<Long, QuizAttempt> found = attempts.findBy(spec, q -> q.all()).stream().collect(Collectors.toMap(QuizAttempt::getId, Function.identity()));
        Set<Long> already = certificates.findIssuedByAttemptIds(found.keySet()).stream().map(Certificate::getAttemptId).collect(Collectors.toSet());
        List<CertificateBulkView.Skipped> skipped = new ArrayList<>();
        List<QuizAttempt> ready = new ArrayList<>();
        for (Long id : wanted) {
            QuizAttempt a = found.get(id);
            String reason = a == null ? "NOT_FOUND" : ineligible(a, already.contains(id));
            if (reason != null) skipped.add(new CertificateBulkView.Skipped(id, reason));
            else ready.add(a);
        }
        if (!ready.isEmpty()) {
            Organisation owner = organisations.findById(quiz.getOwnerOrganisationId()).orElseThrow(() -> new NotFoundException("Organisation", quiz.getOwnerOrganisationId()));
            Map<Long, User> byId = users.findAllById(ready.stream().map(QuizAttempt::getUserId).collect(Collectors.toSet())).stream()
                    .collect(Collectors.toMap(User::getUserId, Function.identity()));
            var codes = freshCodes(ready.size()).iterator();
            Instant now = Instant.now();
            for (QuizAttempt a : ready) {
                Certificate c = create(a, scope.actor().author(), codes.next(), now);
                record(c, a, quiz, owner, byId.get(a.getUserId()));
            }
        }
        return new CertificateBulkView(ready.size(), skipped.size(), skipped);
    }

    private static String ineligible(QuizAttempt a, boolean alreadyIssued) {
        if (a.getStatus() != AttemptStatus.PUBLISHED) return "NOT_PUBLISHED";
        if (!Boolean.TRUE.equals(a.getPassed())) return "NOT_PASSED";
        if (alreadyIssued) return "ALREADY_ISSUED";
        return null;
    }

    private static ApiException refusal(String reason) {
        return switch (reason) {
            case "NOT_PUBLISHED" -> new ApiException(HttpStatus.CONFLICT, "ATTEMPT_NOT_PUBLISHED", "A certificate can only be issued for a published result.");
            case "NOT_PASSED" -> new ApiException(HttpStatus.CONFLICT, "NOT_PASSED", "A certificate can only be issued for a passed attempt.");
            default -> new ApiException(HttpStatus.CONFLICT, "ALREADY_ISSUED", "A certificate has already been issued for this attempt.");
        };
    }

    /** n certificate codes that nobody uses yet (one query). */
    private Set<String> freshCodes(int n) {
        Set<String> fresh = new LinkedHashSet<>();
        while (fresh.size() < n) {
            Set<String> candidate = new LinkedHashSet<>();
            while (candidate.size() < n - fresh.size()) candidate.add(VerificationCodes.newCertificateCode());
            candidate.removeAll(certificates.existingCodes(candidate));
            fresh.addAll(candidate);
        }
        return fresh;
    }

    private Certificate create(QuizAttempt a, Long issuedBy, String code, Instant now) {
        Certificate c = new Certificate();
        c.setAttemptId(a.getId());
        c.setUserId(a.getUserId());
        c.setOrganisationId(a.getOrganisationId());
        c.setVerificationCode(code);
        c.setIssuedBy(issuedBy);
        c.setIssuedAt(now);
        return certificates.save(c);
    }

    /** Audit and the one e-mail of a new certificate. */
    private void record(Certificate c, QuizAttempt a, Quiz quiz, Organisation owner, User student) {
        audit.record(c.getIssuedBy(), c.getOrganisationId(), AuditAction.CERTIFICATE_ISSUED, "CERTIFICATE", c.getId(),
                "attempt=" + a.getId() + ", quiz=" + a.getQuizId() + ", code=" + c.getVerificationCode());
        if (student != null && student.isActive() && EmailService.isValidAddress(student.getEmail())) {
            String name = SpecSupport.hasText(student.getFirstName()) ? student.getFirstName().trim() : student.getUsername();
            mail.queue("certificate-issued", () -> emails.queue(new EmailRequest("certificate-issued", Map.of("recipientName", name, "quizTitle", quiz.getTitle(),
                    "ownerName", cards.ownerName(owner), "verificationCode", c.getVerificationCode(),
                    "certificatesLink", publicBaseUrl + "/certificates"),
                    student.getEmail(), name, c.getOrganisationId(), c.getIssuedBy(), "cert:" + c.getId())
                    .withAttachments(List.of(EmailAttachmentRef.certificate(c.getId(), "certificate-" + c.getVerificationCode() + ".pdf")))));
        }
    }

    // ---------------------------------------------------------------- revoke

    /** ISSUED to REVOKED with a reason (1 to 500 characters). A certificate already revoked is a 409. */
    @Transactional
    public CertificateView revoke(long certificateId, String reason) {
        Scope scope = scopes.current();
        String why = reason == null ? "" : reason.trim();
        if (why.isEmpty()) throw new FieldValidationException("reason", "Give the reason for revoking this certificate");
        if (why.length() > 500) throw new FieldValidationException("reason", "The reason must be at most 500 characters");
        Certificate peek = certificates.findById(certificateId).orElseThrow(() -> new NotFoundException("Certificate", certificateId));
        if (!attempts.findBy(access.visibleById(scope, peek.getAttemptId()), q -> q.exists())) throw new NotFoundException("Certificate", certificateId);
        Certificate c = certificates.lockById(certificateId).orElseThrow(() -> new NotFoundException("Certificate", certificateId));
        c.revoke(scope.actor().author(), why, Instant.now());
        audit.record(scope.actor().author(), c.getOrganisationId(), AuditAction.CERTIFICATE_REVOKED, "CERTIFICATE", c.getId(),
                "attempt=" + c.getAttemptId() + ", code=" + c.getVerificationCode() + ", reason=" + why);
        return views(List.of(c), true).get(0);
    }

    // ---------------------------------------------------------------- student

    /** The caller's own certificates, newest first, cursor-paged (revoked ones stay in the list with their status). */
    @Transactional(readOnly = true)
    public CursorPage<CertificateView> mine(Long cursor, int limit) {
        long me = lookup.context().userId();
        List<Certificate> rows = CursorPaging.fetch(certificates, (root, query, cb) -> cb.equal(root.get("userId"), me), cursor, limit);
        return CursorPaging.page(rows, limit, Certificate::getId, page -> views(page, false));
    }

    // ---------------------------------------------------------------- PDF

    /** The student's own ISSUED certificate, or one inside the staff member's scope (a revoked one is stamped REVOKED for staff). */
    @Transactional(readOnly = true)
    public ResultCardService.Pdf pdf(long certificateId) {
        long me = lookup.context().userId();
        Certificate c = certificates.findById(certificateId).orElseThrow(() -> new NotFoundException("Certificate", certificateId));
        if (c.getUserId() != me) {
            Scope scope = access.staffScope();
            if (scope == null || !attempts.findBy(access.visibleById(scope, c.getAttemptId()), q -> q.exists())) throw new NotFoundException("Certificate", certificateId);
        } else if (c.getStatus() == CertificateStatus.REVOKED) {
            throw new ApiException(HttpStatus.CONFLICT, "CERTIFICATE_REVOKED", "This certificate has been revoked.");
        }
        return render(c);
    }

    /** The PDF of an ISSUED certificate for an email attachment (no signed-in caller; the email was queued for this student). Empty when revoked or gone. */
    @Transactional(readOnly = true)
    public java.util.Optional<ResultCardService.Pdf> pdfForEmail(long certificateId) {
        Certificate c = certificates.findById(certificateId).orElse(null);
        if (c == null || c.getStatus() != CertificateStatus.ISSUED) return java.util.Optional.empty();
        return java.util.Optional.of(render(c));
    }

    private ResultCardService.Pdf render(Certificate c) {
        QuizAttempt a = attempts.findById(c.getAttemptId()).orElseThrow(() -> new NotFoundException("Attempt", c.getAttemptId()));
        Quiz quiz = quizzes.findById(a.getQuizId()).orElseThrow(() -> new NotFoundException("Quiz", a.getQuizId()));
        Organisation owner = organisations.findById(a.getOrganisationId()).orElseThrow(() -> new NotFoundException("Organisation", a.getOrganisationId()));
        User student = users.findById(a.getUserId()).orElseThrow(() -> new NotFoundException("User", a.getUserId()));
        CertificatePdf.Data data = cards.certificateData(ResultCardService.displayName(student), quiz.getTitle(), owner, a.getPercentage(),
                quiz.isShowGrades() ? a.getGrade() : null, c.getIssuedAt(), c.getVerificationCode(), c.getStatus() == CertificateStatus.REVOKED);
        return new ResultCardService.Pdf(CertificatePdf.render(data, cards.certificateImages(owner, student)), "certificate-" + c.getVerificationCode() + ".pdf");
    }

    // ---------------------------------------------------------------- views

    /** One view per certificate with the quiz, owner, student and result of the whole page loaded in a few queries. */
    private List<CertificateView> views(List<Certificate> page, boolean staff) {
        if (page.isEmpty()) return List.of();
        List<Long> attemptIds = page.stream().map(Certificate::getAttemptId).toList();
        Map<Long, Object[]> fields = new HashMap<>();
        for (Object[] r : attempts.resultFieldsOf(attemptIds)) fields.put((Long) r[0], r);
        Map<Long, Long> quizOf = new HashMap<>();
        fields.forEach((id, f) -> quizOf.put(id, (Long) f[3]));
        Map<Long, Quiz> quizById = quizzes.findAllById(new LinkedHashSet<>(quizOf.values())).stream().collect(Collectors.toMap(Quiz::getQuizId, Function.identity()));
        Map<Long, Organisation> owners = organisations.findAllById(page.stream().map(Certificate::getOrganisationId).collect(Collectors.toSet())).stream()
                .collect(Collectors.toMap(Organisation::getId, Function.identity()));
        Map<Long, String> names = new HashMap<>();
        if (staff) users.findAllById(page.stream().map(Certificate::getUserId).collect(Collectors.toSet())).forEach(u -> names.put(u.getUserId(), ResultCardService.displayName(u)));
        List<CertificateView> out = new ArrayList<>();
        for (Certificate c : page) {
            Object[] f = fields.get(c.getAttemptId());
            Quiz quiz = quizById.get(quizOf.get(c.getAttemptId()));
            Organisation owner = owners.get(c.getOrganisationId());
            out.add(view(c, quiz, owner, names.get(c.getUserId()), f == null ? null : (BigDecimal) f[1], f == null ? null : (String) f[2], staff));
        }
        return out;
    }

    private CertificateView view(Certificate c, Quiz quiz, Organisation owner, String studentName, BigDecimal percentage, String grade, boolean staff) {
        return new CertificateView(c.getId(), c.getAttemptId(), quiz == null ? null : quiz.getQuizId(), quiz == null ? null : quiz.getTitle(),
                owner == null ? null : cards.ownerName(owner), staff ? studentName : null, c.getStatus(), c.getVerificationCode(),
                cards.verifyUrl(c.getVerificationCode()), percentage, quiz == null || quiz.isShowGrades() ? grade : null, c.getIssuedAt(),
                c.getRevokedAt(), staff ? c.getRevokeReason() : null);
    }
}
