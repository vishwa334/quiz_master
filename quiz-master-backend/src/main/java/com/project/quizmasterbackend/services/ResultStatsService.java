package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.dto.ResultSummaryView;
import com.project.quizmasterbackend.dto.StudentResultItem;
import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.imports.CsvWriter;
import com.project.quizmasterbackend.models.AttemptStatus;
import com.project.quizmasterbackend.models.Certificate;
import com.project.quizmasterbackend.models.GradeBand;
import com.project.quizmasterbackend.models.Membership;
import com.project.quizmasterbackend.models.MembershipRole;
import com.project.quizmasterbackend.models.OrganisationType;
import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.models.QuizAttempt;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.repository.CertificateRepository;
import com.project.quizmasterbackend.repository.MembershipRepository;
import com.project.quizmasterbackend.repository.QuizAttemptRepository;
import com.project.quizmasterbackend.repository.QuizRepository;
import com.project.quizmasterbackend.repository.UserRepository;
import com.project.quizmasterbackend.services.AttemptRows.Row;
import com.project.quizmasterbackend.services.AttemptStaffScope.Scope;
import com.project.quizmasterbackend.support.GradeRules;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Staff reports on results: a quiz at a glance, its results as a streamed CSV, and one student's result history. All of them cover
 * only what the caller may see (a teacher: students of their departments) and only evaluated or published attempts, and are read in
 * pages of light rows so memory stays constant however many attempts there are.
 */
@Service
public class ResultStatsService {

    static final int PAGE = 500;
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT);

    private final AttemptStaffScope scopes;
    private final AttemptRows rows;
    private final QuizRepository quizzes;
    private final QuizAttemptRepository attempts;
    private final UserRepository users;
    private final MembershipRepository memberships;
    private final CertificateRepository certificates;
    private final GradeScaleService scales;

    public ResultStatsService(AttemptStaffScope scopes, AttemptRows rows, QuizRepository quizzes, QuizAttemptRepository attempts,
                              UserRepository users, MembershipRepository memberships, CertificateRepository certificates, GradeScaleService scales) {
        this.scopes = scopes;
        this.rows = rows;
        this.quizzes = quizzes;
        this.attempts = attempts;
        this.users = users;
        this.memberships = memberships;
        this.certificates = certificates;
        this.scales = scales;
    }

    // ---------------------------------------------------------------- summary

    @Transactional(readOnly = true)
    public ResultSummaryView summary(long quizId) {
        Scope scope = scopes.current();
        Quiz quiz = requireQuiz(quizId, scope);
        List<GradeBand> bands = scales.bandsFor(quiz.getOwnerOrganisationId());
        Specification<QuizAttempt> spec = quizResults(scope, quizId);

        long count = 0, published = 0, passed = 0, failed = 0, timeCount = 0, timeSum = 0;
        BigDecimal sumScore = BigDecimal.ZERO, sumPct = BigDecimal.ZERO;
        BigDecimal hiScore = null, loScore = null, hiPct = null, loPct = null;
        Map<String, Long> grades = new LinkedHashMap<>();
        for (GradeBand b : bands) grades.put(b.grade(), 0L);
        Long cursor = null;
        while (true) {
            List<Row> page = rows.fetch(spec, cursor, true, PAGE);
            for (Row r : page) {
                count++;
                if (r.status() == AttemptStatus.PUBLISHED) published++;
                BigDecimal score = r.score() == null ? BigDecimal.ZERO : r.score();
                BigDecimal pct = percentage(r);
                sumScore = sumScore.add(score);
                sumPct = sumPct.add(pct);
                hiScore = hiScore == null || score.compareTo(hiScore) > 0 ? score : hiScore;
                loScore = loScore == null || score.compareTo(loScore) < 0 ? score : loScore;
                hiPct = hiPct == null || pct.compareTo(hiPct) > 0 ? pct : hiPct;
                loPct = loPct == null || pct.compareTo(loPct) < 0 ? pct : loPct;
                if (Boolean.TRUE.equals(r.passed())) passed++;
                else if (Boolean.FALSE.equals(r.passed())) failed++;
                if (r.timeTakenSeconds() != null) {
                    timeCount++;
                    timeSum += r.timeTakenSeconds();
                }
                String g = gradeOf(r, bands);
                if (g != null) grades.merge(g, 1L, Long::sum);
            }
            if (page.size() < PAGE) break;
            cursor = page.get(page.size() - 1).id();
        }
        List<ResultSummaryView.GradeCount> distribution = quiz.isShowGrades()
                ? grades.entrySet().stream().map(e -> new ResultSummaryView.GradeCount(e.getKey(), e.getValue())).toList() : null;
        if (count == 0) {
            return new ResultSummaryView(0, 0, 0, null, null, null, null, null, null, 0, 0, null, distribution, null);
        }
        BigDecimal n = BigDecimal.valueOf(count);
        BigDecimal passRate = passed + failed == 0 ? null
                : BigDecimal.valueOf(passed).multiply(BigDecimal.valueOf(100)).divide(BigDecimal.valueOf(passed + failed), 2, RoundingMode.HALF_UP);
        return new ResultSummaryView(count, published, count - published, sumScore.divide(n, 2, RoundingMode.HALF_UP), sumPct.divide(n, 2, RoundingMode.HALF_UP),
                hiScore, loScore, hiPct, loPct, passed, failed, passRate, distribution, timeCount == 0 ? null : (int) Math.round((double) timeSum / timeCount));
    }

    // ---------------------------------------------------------------- CSV

    /**
     * Writes the quiz's results as CSV (UTF-8 with a byte order mark so Excel reads names right), one page of attempts at a time.
     * The quiz and the scope are checked first; {@code open} is called with the file name only then, so a 404 never starts a download.
     * Every cell that could be read as a spreadsheet formula (= + - @) is prefixed with a quote.
     */
    @Transactional(readOnly = true)
    public void exportCsv(long quizId, Function<String, OutputStream> open) throws IOException {
        Scope scope = scopes.current();
        Quiz quiz = requireQuiz(quizId, scope);
        List<GradeBand> bands = scales.bandsFor(quiz.getOwnerOrganisationId());
        boolean college = scope.actor().kind() == com.project.quizmasterbackend.tenant.QuizActor.Kind.COLLEGE;
        Specification<QuizAttempt> spec = quizResults(scope, quizId);
        OutputStream stream = open.apply("results-" + quiz.getSlug().replaceAll("[^A-Za-z0-9._-]", "_") + "-" + quiz.getQuizId() + ".csv");
        Writer out = new OutputStreamWriter(stream, StandardCharsets.UTF_8);
        out.write('\uFEFF');
        writeRow(out, java.util.Arrays.asList("Attempt ID", "Student", "Username", "Registration no", "Department", "Attempt", "Status", "Submitted (IST)", "Score",
                "Max score", "Percentage", quiz.isShowGrades() ? "Grade" : "", "Result", "Verification code", "Published (IST)", "Certificate"));
        Long cursor = null;
        while (true) {
            List<Row> page = rows.fetch(spec, cursor, true, PAGE);
            Set<Long> userIds = page.stream().map(Row::userId).collect(Collectors.toSet());
            Map<Long, User> byId = users.findAllById(userIds).stream().collect(Collectors.toMap(User::getUserId, Function.identity()));
            Map<Long, Membership> student = new HashMap<>();
            if (college && !userIds.isEmpty()) {
                for (Membership m : memberships.findActiveStudents(scope.organisationId(), userIds)) student.put(m.getUser().getUserId(), m);
            }
            Map<Long, Certificate> certs = certificates.findIssuedByAttemptIds(page.stream().map(Row::id).toList()).stream()
                    .collect(Collectors.toMap(Certificate::getAttemptId, Function.identity(), (x, y) -> x));
            for (Row r : page) {
                User u = byId.get(r.userId());
                Membership m = student.get(r.userId());
                String dept = m == null ? "" : m.getDepartments().stream().map(d -> d.getName()).sorted().collect(Collectors.joining("; "));
                writeRow(out, java.util.Arrays.asList(String.valueOf(r.id()), u == null ? "" : ResultCardService.displayName(u), u == null ? "" : u.getUsername(),
                        m == null || m.getRegistrationNo() == null ? "" : m.getRegistrationNo(), dept, String.valueOf(r.attemptNo()), r.status().name(),
                        stamp(r.submittedAt()), plain(r.score()), plain(r.maxScore()), plain(percentage(r)),
                        quiz.isShowGrades() && gradeOf(r, bands) != null ? gradeOf(r, bands) : "",
                        r.passed() == null ? "" : r.passed() ? "Pass" : "Fail", r.verificationCode() == null ? "" : r.verificationCode(),
                        stamp(r.publishedAt()), certs.containsKey(r.id()) ? certs.get(r.id()).getVerificationCode() : ""));
            }
            out.flush();
            if (page.size() < PAGE) break;
            cursor = page.get(page.size() - 1).id();
        }
        out.flush();
    }

    private static void writeRow(Writer out, List<String> cells) throws IOException {
        for (int i = 0; i < cells.size(); i++) {
            if (i > 0) out.write(',');
            out.write(CsvWriter.cell(cells.get(i)));
        }
        out.write("\r\n");
    }

    // ---------------------------------------------------------------- one student's results

    /** The evaluated and published attempts of a student at the caller's organisation's quizzes inside the caller's scope, newest first. */
    @Transactional(readOnly = true)
    public CursorPage<StudentResultItem> studentResults(long userId, Long cursor, int limit) {
        Scope scope = scopes.current();
        requireStudentInScope(scope, userId);
        Specification<QuizAttempt> spec = Specification.<QuizAttempt>where(scopes.visible(scope)).and(AttemptRows.reportable())
                .and((root, query, cb) -> cb.equal(root.get("userId"), userId));
        List<Row> fetched = rows.fetch(spec, cursor, false, limit + 1);
        boolean more = fetched.size() > limit;
        List<Row> page = more ? fetched.subList(0, limit) : fetched;
        Map<Long, Quiz> quizById = quizzes.findAllById(page.stream().map(Row::quizId).collect(Collectors.toSet())).stream()
                .collect(Collectors.toMap(Quiz::getQuizId, Function.identity()));
        Map<Long, Certificate> certs = certificates.findIssuedByAttemptIds(page.stream().map(Row::id).toList()).stream()
                .collect(Collectors.toMap(Certificate::getAttemptId, Function.identity(), (x, y) -> x));
        List<GradeBand> bands = scales.bandsFor(scope.organisationId());
        List<StudentResultItem> items = new ArrayList<>();
        for (Row r : page) {
            Quiz q = quizById.get(r.quizId());
            Certificate c = certs.get(r.id());
            items.add(new StudentResultItem(r.id(), r.quizId(), q == null ? null : q.getTitle(), r.attemptNo(), r.status(), r.submittedAt(), r.score(),
                    r.maxScore(), percentage(r), q != null && !q.isShowGrades() ? null : gradeOf(r, bands), r.passed(), r.publishedAt(),
                    r.verificationCode(), c == null ? null : c.getId()));
        }
        return new CursorPage<>(items, more ? page.get(page.size() - 1).id() : null);
    }

    /** A student is in scope when they belong to the college (and to one of a teacher's departments), or, for a creator or the platform, took one of its quizzes. */
    private void requireStudentInScope(Scope scope, long userId) {
        boolean ok;
        if (scope.actor().kind() == com.project.quizmasterbackend.tenant.QuizActor.Kind.COLLEGE) {
            ok = memberships.findOfUserInOrganisation(userId, scope.organisationId()).stream()
                    .filter(m -> m.getRole() == MembershipRole.STUDENT)
                    .anyMatch(m -> scope.departments() == null || m.getDepartments().stream().anyMatch(d -> scope.departments().contains(d.getId())));
        } else {
            Specification<QuizAttempt> spec = Specification.<QuizAttempt>where(scopes.visible(scope)).and((root, query, cb) -> cb.equal(root.get("userId"), userId));
            ok = attempts.findBy(spec, q -> q.exists());
        }
        if (!ok) throw new NotFoundException("Student", userId);
    }

    // ---------------------------------------------------------------- helpers

    private Quiz requireQuiz(long quizId, Scope scope) {
        return quizzes.findByQuizIdAndOwnerOrganisationId(quizId, scope.organisationId()).orElseThrow(() -> new NotFoundException("Quiz", quizId));
    }

    private Specification<QuizAttempt> quizResults(Scope scope, long quizId) {
        return Specification.<QuizAttempt>where(scopes.visible(scope)).and(AttemptRows.reportable())
                .and((root, query, cb) -> cb.equal(root.get("quizId"), quizId));
    }

    /** The frozen percentage, or the one worked out now for an attempt that is evaluated but not published yet. */
    private static BigDecimal percentage(Row r) {
        return r.percentage() != null ? r.percentage() : GradeRules.percentage(r.score(), r.maxScore());
    }

    private static String gradeOf(Row r, List<GradeBand> bands) {
        return r.status() == AttemptStatus.PUBLISHED ? r.grade() : GradeRules.gradeOf(bands, percentage(r), r.maxScore());
    }

    private static String plain(BigDecimal v) {
        return v == null ? "" : v.stripTrailingZeros().toPlainString();
    }

    private static String stamp(Instant at) {
        return at == null ? "" : STAMP.format(at.atZone(IST));
    }
}
