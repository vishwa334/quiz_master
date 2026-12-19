package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.dto.ResultCardView;
import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.models.AttemptAnswer;
import com.project.quizmasterbackend.models.AttemptStatus;
import com.project.quizmasterbackend.models.Category;
import com.project.quizmasterbackend.models.CreatorProfile;
import com.project.quizmasterbackend.models.ExamSnapshot;
import com.project.quizmasterbackend.models.Membership;
import com.project.quizmasterbackend.models.MembershipRole;
import com.project.quizmasterbackend.models.Organisation;
import com.project.quizmasterbackend.models.OrganisationType;
import com.project.quizmasterbackend.models.QuestionType;
import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.models.QuizAttempt;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.pdf.CertificatePdf;
import com.project.quizmasterbackend.pdf.PdfImages;
import com.project.quizmasterbackend.pdf.ResultCardPdf;
import com.project.quizmasterbackend.repository.AttemptAnswerRepository;
import com.project.quizmasterbackend.repository.CategoryRepository;
import com.project.quizmasterbackend.repository.CreatorProfileRepository;
import com.project.quizmasterbackend.repository.MembershipRepository;
import com.project.quizmasterbackend.repository.OrganisationRepository;
import com.project.quizmasterbackend.repository.QuizAttemptRepository;
import com.project.quizmasterbackend.repository.QuizRepository;
import com.project.quizmasterbackend.repository.UserRepository;
import com.project.quizmasterbackend.support.GradeRules;
import com.project.quizmasterbackend.support.SpecSupport;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The result card of an attempt (JSON for the web page, PDF for download). Access is decided by {@link AttemptReadAccess}.
 * Everything on the card comes from the attempt and its frozen snapshot, so it never changes after publishing; the owner's name
 * and logo and the student's name and photo are those of today. A card of an attempt that is not published yet (staff only) is a
 * PREVIEW: its percentage and grade are worked out now, and it has no verification code.
 */
@Service
public class ResultCardService {

    private final AttemptReadAccess access;
    private final QuizRepository quizzes;
    private final OrganisationRepository organisations;
    private final UserRepository users;
    private final MembershipRepository memberships;
    private final CreatorProfileRepository creators;
    private final CategoryRepository categories;
    private final AttemptAnswerRepository answers;
    private final GradeScaleService scales;
    private final MediaUrls urls;
    private final MediaService media;
    private final String publicBaseUrl;
    private final QuizAttemptRepository attemptRepository;

    public ResultCardService(AttemptReadAccess access, QuizRepository quizzes, OrganisationRepository organisations, UserRepository users,
                             MembershipRepository memberships, CreatorProfileRepository creators, CategoryRepository categories,
                             AttemptAnswerRepository answers, GradeScaleService scales, MediaUrls urls, MediaService media,
                             @Value("${app.public-base-url:http://localhost:3000}") String publicBaseUrl, QuizAttemptRepository attemptRepository) {
        this.attemptRepository = attemptRepository;
        this.access = access;
        this.quizzes = quizzes;
        this.organisations = organisations;
        this.users = users;
        this.memberships = memberships;
        this.creators = creators;
        this.categories = categories;
        this.answers = answers;
        this.scales = scales;
        this.urls = urls;
        this.media = media;
        this.publicBaseUrl = publicBaseUrl.replaceAll("/+$", "");
    }

    /** A PDF ready to send, with a sensible file name. */
    public record Pdf(byte[] bytes, String fileName) {
    }

    @Transactional(readOnly = true)
    public ResultCardView card(long attemptId) {
        return build(access.resolve(attemptId).attempt()).card();
    }

    @Transactional(readOnly = true)
    public Pdf pdf(long attemptId) {
        Built b = build(access.resolve(attemptId).attempt());
        PdfImages images = new PdfImages(pdfImage(b.logoMediaId()), pdfImage(b.photoMediaId()));
        String name = b.card().verificationCode() == null ? "result-card-preview-" + attemptId + ".pdf" : "result-card-" + b.card().verificationCode() + ".pdf";
        return new Pdf(ResultCardPdf.render(b.card(), images), name);
    }

    /**
     * The PDF of a PUBLISHED attempt for an email attachment: no signed-in caller (the dispatcher has none), so the access check is the
     * caller's job; the email was queued for exactly this student. Empty when the attempt is gone or is not published.
     */
    @Transactional(readOnly = true)
    public java.util.Optional<Pdf> pdfForEmail(long attemptId) {
        QuizAttempt a = attemptRepository.findById(attemptId).orElse(null);
        if (a == null || a.getStatus() != AttemptStatus.PUBLISHED) return java.util.Optional.empty();
        Built b = build(a);
        PdfImages images = new PdfImages(pdfImage(b.logoMediaId()), pdfImage(b.photoMediaId()));
        return java.util.Optional.of(new Pdf(ResultCardPdf.render(b.card(), images), "result-card-" + b.card().verificationCode() + ".pdf"));
    }

    /** The card for code that already holds the loaded attempt (certificates reuse the same pieces). */
    private record Built(ResultCardView card, Long logoMediaId, Long photoMediaId) {
    }

    private Built build(QuizAttempt a) {
        Quiz quiz = quizzes.findById(a.getQuizId()).orElseThrow(() -> new NotFoundException("Quiz", a.getQuizId()));
        Organisation owner = organisations.findById(a.getOrganisationId()).orElseThrow(() -> new NotFoundException("Organisation", a.getOrganisationId()));
        User student = users.findById(a.getUserId()).orElseThrow(() -> new NotFoundException("User", a.getUserId()));
        boolean published = a.getStatus() == AttemptStatus.PUBLISHED;

        ResultCardView.Branding branding = branding(owner);
        ResultCardView.Student who = student(student, owner);
        ResultCardView.Exam exam = new ResultCardView.Exam(quiz.getQuizId(), quiz.getTitle(), categoryPath(quiz), a.getAttemptNo(), a.getStartedAt(),
                a.getSubmittedAt(), a.getTimeTakenSeconds());

        BigDecimal percentage = published && a.getPercentage() != null ? a.getPercentage() : GradeRules.percentage(a.getScore(), a.getMaxScore());
        String grade = published ? a.getGrade() : GradeRules.gradeOf(scales.bandsFor(owner.getId()), percentage, a.getMaxScore());
        List<AttemptAnswer> rows = a.getSnapshot().questions().isEmpty() ? List.of() : answers.findByAttemptId(a.getId());
        ResultCardView.Score score = new ResultCardView.Score(a.getMaxScore(), a.getScore(), percentage, quiz.isShowGrades() ? grade : null, a.getPassed(),
                a.getSnapshot().passMarks(), a.getCorrectCount(), a.getIncorrectCount(), a.getUnattemptedCount(), byType(a.getSnapshot(), rows));

        String code = published ? a.getVerificationCode() : null;
        ResultCardView card = new ResultCardView(a.getId(), published ? ResultCardView.PUBLISHED : ResultCardView.PREVIEW, branding, who, exam, score,
                evaluator(rows), published ? a.getPublishedAt() : null, code, code == null ? null : verifyUrl(code), quiz.isShowGrades());
        return new Built(card, owner.getType() == OrganisationType.COLLEGE ? owner.getLogoMediaId() : null, student.getPhotoMediaId());
    }

    public String verifyUrl(String code) {
        return publicBaseUrl + "/verify/" + code;
    }

    ResultCardView.Branding branding(Organisation owner) {
        return switch (owner.getType()) {
            case COLLEGE -> new ResultCardView.Branding(OrganisationType.COLLEGE, owner.getName(), urls.urlOf(owner.getLogoMediaId()));
            case INDIVIDUAL -> new ResultCardView.Branding(OrganisationType.INDIVIDUAL, creatorName(owner), null);
            case PLATFORM -> new ResultCardView.Branding(OrganisationType.PLATFORM, owner.getName(), null);
        };
    }

    /** The creator's display name (their public page name), else the workspace name. */
    String creatorName(Organisation owner) {
        return creators.findById(owner.getId()).map(CreatorProfile::getDisplayName).filter(SpecSupport::hasText).orElse(owner.getName());
    }

    /** The issuer's name for documents (college name, creator name or Quiz Master). */
    public String ownerName(Organisation owner) {
        return owner.getType() == OrganisationType.INDIVIDUAL ? creatorName(owner) : owner.getName();
    }

    private ResultCardView.Student student(User u, Organisation owner) {
        String registrationNo = null;
        List<String> departments = List.of();
        String college = null;
        if (owner.getType() == OrganisationType.COLLEGE) {
            college = owner.getName();
            Membership m = memberships.findOfUserInOrganisation(u.getUserId(), owner.getId()).stream()
                    .filter(x -> x.getRole() == MembershipRole.STUDENT).findFirst().orElse(null);
            if (m != null) {
                registrationNo = m.getRegistrationNo();
                departments = m.getDepartments().stream().map(d -> d.getName()).sorted().toList();
            }
        }
        return new ResultCardView.Student(displayName(u), u.getUsername(), registrationNo, departments, college, urls.urlOf(u.getPhotoMediaId()));
    }

    public static String displayName(User u) {
        String name = ((u.getFirstName() == null ? "" : u.getFirstName()) + " " + (u.getLastName() == null ? "" : u.getLastName())).trim();
        return name.isEmpty() ? u.getUsername() : name;
    }

    /** Subject and sub-category of the quiz, top level first. */
    private List<String> categoryPath(Quiz quiz) {
        Category c = quiz.getCategory();
        if (c == null) return List.of();
        List<String> path = new ArrayList<>();
        path.add(c.getTitle());
        if (c.getParentId() != null) categories.findById(c.getParentId()).ifPresent(p -> path.add(0, p.getTitle()));
        return path;
    }

    /** Questions, maximum marks and marks obtained per question type (nothing for results recorded before the exam engine existed). */
    private static List<ResultCardView.TypeMarks> byType(ExamSnapshot snapshot, List<AttemptAnswer> rows) {
        if (snapshot.questions().isEmpty()) return List.of();
        Map<Long, AttemptAnswer> byQuestion = new HashMap<>();
        rows.forEach(r -> byQuestion.put(r.getQuestionId(), r));
        Map<QuestionType, int[]> counts = new EnumMap<>(QuestionType.class);
        Map<QuestionType, BigDecimal[]> marks = new EnumMap<>(QuestionType.class);
        for (ExamSnapshot.Q q : snapshot.questions()) {
            counts.computeIfAbsent(q.type(), t -> new int[1])[0]++;
            BigDecimal[] m = marks.computeIfAbsent(q.type(), t -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
            m[0] = m[0].add(q.marks());
            AttemptAnswer r = byQuestion.get(q.id());
            BigDecimal got = r == null ? null : r.getAwardedMarks() != null ? r.getAwardedMarks() : r.getAutoMarks();
            if (got != null) m[1] = m[1].add(got);
        }
        List<ResultCardView.TypeMarks> out = new ArrayList<>();
        counts.forEach((t, c) -> out.add(new ResultCardView.TypeMarks(t, c[0], marks.get(t)[0].setScale(2), marks.get(t)[1].setScale(2))));
        return out;
    }

    /** The person who marked the written answers (the last one to), else nobody: objective answers are marked by the system. */
    private String evaluator(List<AttemptAnswer> rows) {
        Long id = rows.stream().filter(r -> r.getEvaluatedBy() != null && r.getEvaluatedAt() != null)
                .max(Comparator.comparing(AttemptAnswer::getEvaluatedAt)).map(AttemptAnswer::getEvaluatedBy).orElse(null);
        if (id == null) return null;
        return users.findById(id).map(ResultCardService::displayName).orElse(null);
    }

    /** PNG or JPEG bytes for the PDF; WebP (which the PDF library cannot read) and anything missing give null. */
    byte[] pdfImage(Long mediaId) {
        MediaService.Image img = media.image(mediaId);
        if (img == null) return null;
        return img.contentType().equals("image/png") || img.contentType().equals("image/jpeg") ? img.bytes() : null;
    }

    // ---------------------------------------------------------------- certificate pictures (same rules)

    /** The pictures a certificate of this owner and student shows. */
    PdfImages certificateImages(Organisation owner, User student) {
        Long logo = owner.getType() == OrganisationType.COLLEGE ? owner.getLogoMediaId() : null;
        return new PdfImages(pdfImage(logo), null);
    }

    CertificatePdf.Data certificateData(String studentName, String quizTitle, Organisation owner, BigDecimal percentage, String grade,
                                        java.time.Instant issuedAt, String code, boolean revoked) {
        return new CertificatePdf.Data(studentName, quizTitle, ownerName(owner), owner.getType(), percentage, grade, issuedAt, code, verifyUrl(code), revoked);
    }
}
