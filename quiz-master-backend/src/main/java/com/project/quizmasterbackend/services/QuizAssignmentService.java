package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.dto.QuizAssignmentRequest;
import com.project.quizmasterbackend.dto.QuizAssignmentResult;
import com.project.quizmasterbackend.dto.QuizAssignmentView;
import com.project.quizmasterbackend.email.EmailRequest;
import com.project.quizmasterbackend.email.EmailService;
import com.project.quizmasterbackend.email.MailAfterCommit;
import com.project.quizmasterbackend.email.NotificationCategory;
import com.project.quizmasterbackend.email.NotificationService;
import com.project.quizmasterbackend.exceptions.ApiException;
import com.project.quizmasterbackend.exceptions.FieldValidationException;
import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.models.AuditAction;
import com.project.quizmasterbackend.models.Department;
import com.project.quizmasterbackend.models.DepartmentStatus;
import com.project.quizmasterbackend.models.Membership;
import com.project.quizmasterbackend.models.MembershipRole;
import com.project.quizmasterbackend.models.MembershipStatus;
import com.project.quizmasterbackend.models.Organisation;
import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.models.QuizAssignment;
import com.project.quizmasterbackend.models.QuizStatus;
import com.project.quizmasterbackend.models.QuizVisibility;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.repository.DepartmentRepository;
import com.project.quizmasterbackend.repository.MembershipRepository;
import com.project.quizmasterbackend.repository.OrganisationRepository;
import com.project.quizmasterbackend.repository.QuizAssignmentRepository;
import com.project.quizmasterbackend.support.CursorPaging;
import com.project.quizmasterbackend.support.SpecSupport;
import com.project.quizmasterbackend.tenant.QuizActor;
import com.project.quizmasterbackend.tenant.QuizActors;
import com.project.quizmasterbackend.tenant.TenantContext;
import com.project.quizmasterbackend.tenant.TenantHolder;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Giving a college quiz to departments or single students. A college admin may assign to any department and student of
 * the college; a teacher only to departments they teach and to students in those departments (anything else is 403).
 * Another college's department, student, quiz or assignment is a 404. Only quizzes with ORGANISATION visibility of a
 * college can be assigned. Each affected ACTIVE student gets one "quiz-assigned" email once the quiz is PUBLISHED
 * (assigning to a published quiz queues at once; publishing queues for assignments made earlier), deduplicated by
 * assign:{assignmentId}:{userId}.
 */
@Service
public class QuizAssignmentService {

    public static final int MAX_TARGETS = 200;
    static final int EMAIL_BATCH = 500;
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.of("Asia/Kolkata"));

    private final QuizManagementService management;
    private final QuizAssignmentRepository assignments;
    private final DepartmentRepository departments;
    private final MembershipRepository memberships;
    private final OrganisationRepository organisations;
    private final CatalogViews views;
    private final EmailService emails;
    private final AuditService audit;
    private final QuizActors actors;
    private final NotificationService notifications;
    private final MailAfterCommit mail;
    private final AssignedStudents students;
    private final ExamNotifications examNotifications;
    private final String publicBaseUrl;

    public QuizAssignmentService(QuizManagementService management, QuizAssignmentRepository assignments, DepartmentRepository departments,
                                 MembershipRepository memberships, OrganisationRepository organisations, CatalogViews views,
                                 EmailService emails, AuditService audit, QuizActors actors, NotificationService notifications, MailAfterCommit mail,
                                 AssignedStudents students, ExamNotifications examNotifications,
                                 @Value("${app.public-base-url:http://localhost:3000}") String publicBaseUrl) {
        this.notifications = notifications;
        this.mail = mail;
        this.students = students;
        this.examNotifications = examNotifications;
        this.management = management;
        this.assignments = assignments;
        this.departments = departments;
        this.memberships = memberships;
        this.organisations = organisations;
        this.views = views;
        this.emails = emails;
        this.audit = audit;
        this.actors = actors;
        this.publicBaseUrl = publicBaseUrl.replaceAll("/+$", "");
    }

    // ---------------------------------------------------------------- read

    /** Newest first. A teacher sees only the assignments inside their own scope. */
    @Transactional(readOnly = true)
    public CursorPage<QuizAssignmentView> list(long quizId, Long cursor, int limit) {
        QuizActor actor = actors.current();
        management.load(actor, quizId);
        Scope scope = scope(actor);
        Specification<QuizAssignment> spec = (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            p.add(cb.equal(root.get("quizId"), quizId));
            p.add(cb.equal(root.get("organisationId"), actor.organisationId()));
            if (scope.teacher()) p.add(inTeacherScope(root, query.subquery(Long.class), cb, scope, actor.organisationId()));
            return cb.and(p.toArray(new Predicate[0]));
        };
        List<QuizAssignment> rows = CursorPaging.fetch(assignments, spec, cursor, limit);
        return CursorPaging.page(rows, limit, QuizAssignment::getId, this::toViews);
    }

    // ---------------------------------------------------------------- assign / unassign

    @Transactional
    public QuizAssignmentResult assign(long quizId, QuizAssignmentRequest req) {
        QuizActor actor = actors.current();
        Quiz quiz = management.load(actor, quizId);
        requireAssignable(actor, quiz);
        Set<Long> deptIds = distinct(req.departmentIds());
        Set<Long> userIds = distinct(req.userIds());
        if (deptIds.isEmpty() && userIds.isEmpty()) throw new FieldValidationException("departmentIds", "Choose at least one department or student");
        if (deptIds.size() + userIds.size() > MAX_TARGETS) {
            throw new FieldValidationException("departmentIds", "Assign to at most " + MAX_TARGETS + " departments and students at a time");
        }
        Scope scope = scope(actor);
        long org = actor.organisationId();

        Map<Long, Department> depts = departments.findByIdInAndOrganisationId(deptIds, org).stream().collect(Collectors.toMap(Department::getId, d -> d));
        for (Long id : deptIds) if (!depts.containsKey(id)) throw new NotFoundException("Department", id);
        String archived = null;
        for (Department d : depts.values()) {
            if (scope.teacher() && !scope.departments().contains(d.getId())) throw new AccessDeniedException("You can assign only to departments you teach");
            if (d.getStatus() != DepartmentStatus.ACTIVE && archived == null) archived = "Department " + d.getName() + " is archived";
        }
        if (archived != null) throw new FieldValidationException("departmentIds", archived);

        Map<Long, Membership> students = userIds.isEmpty() ? Map.of()
                : memberships.findActiveStudents(org, userIds).stream().collect(Collectors.toMap(m -> m.getUser().getUserId(), m -> m, (a, b) -> a));
        for (Long id : userIds) {
            Membership m = students.get(id);
            if (m == null) throw new NotFoundException("Student", id);
            if (scope.teacher() && m.getDepartments().stream().noneMatch(d -> scope.departments().contains(d.getId()))) {
                throw new AccessDeniedException("You can assign only to students in your departments");
            }
        }

        Set<Long> already = deptIds.isEmpty() ? Set.of() : new java.util.HashSet<>(assignments.assignedDepartmentIds(quizId, deptIds));
        Set<Long> alreadyUsers = userIds.isEmpty() ? Set.of() : new java.util.HashSet<>(assignments.assignedUserIds(quizId, userIds));
        List<QuizAssignment> fresh = new ArrayList<>();
        for (Long id : deptIds) if (!already.contains(id)) fresh.add(QuizAssignment.toDepartment(quizId, org, id, actor.author()));
        for (Long id : userIds) if (!alreadyUsers.contains(id)) fresh.add(QuizAssignment.toStudent(quizId, org, id, actor.author()));
        assignments.saveAll(fresh);
        int skipped = deptIds.size() + userIds.size() - fresh.size();
        if (!fresh.isEmpty()) {
            audit.record(actor.author(), org, AuditAction.QUIZ_ASSIGNED, "QUIZ", quizId,
                    "departments=" + fresh.stream().filter(a -> a.getDepartmentId() != null).map(a -> String.valueOf(a.getDepartmentId())).collect(Collectors.joining(","))
                            + "; students=" + fresh.stream().filter(a -> a.getUserId() != null).count());
            if (quiz.getStatus() == QuizStatus.PUBLISHED) notify(quiz, fresh);
        }
        return new QuizAssignmentResult(toViews(fresh), skipped);
    }

    @Transactional
    public void unassign(long quizId, long assignmentId) {
        QuizActor actor = actors.current();
        Quiz quiz = management.load(actor, quizId);
        QuizAssignment a = assignments.findByIdAndQuizIdAndOrganisationId(assignmentId, quizId, actor.organisationId())
                .orElseThrow(() -> new NotFoundException("Assignment", assignmentId));
        Scope scope = scope(actor);
        if (scope.teacher() && !inScope(a, scope, actor.organisationId())) {
            throw new AccessDeniedException("You can remove only assignments for your own departments and their students");
        }
        assignments.delete(a);
        audit.record(actor.author(), actor.organisationId(), AuditAction.QUIZ_UNASSIGNED, "QUIZ", quizId,
                a.getDepartmentId() != null ? "department=" + a.getDepartmentId() : "student=" + a.getUserId());
        examNotifications.assignmentRemoved(quiz, a, actor.author()); // students no longer reached and not yet started are told
    }

    // ---------------------------------------------------------------- emails

    /** Called when a quiz is published: queues the emails of assignments made while it was still a draft (the dedupe key makes a repeat harmless). */
    @Transactional
    public void notifyExistingAssignments(Quiz quiz) {
        if (quiz.getVisibility() != QuizVisibility.ORGANISATION) return;
        List<QuizAssignment> existing = assignments.findByQuizIdOrderByIdAsc(quiz.getQuizId());
        if (!existing.isEmpty()) notify(quiz, existing);
    }

    private void notify(Quiz quiz, List<QuizAssignment> list) {
        Organisation college = organisations.findById(quiz.getOwnerOrganisationId()).orElse(null);
        String collegeName = college == null ? "Your college" : college.getName();
        String window = windowText(quiz);
        String link = publicBaseUrl + "/my-exams";
        students.forEachPage(list, (a, page) -> {
            // One query for the page: who switched "quiz assigned" emails off. Those get a SKIPPED_PREFERENCE row in the log instead.
            Set<Long> off = notifications.disabledAmong(NotificationCategory.QUIZ_ASSIGNED, page.stream().map(User::getUserId).toList());
            List<Runnable> jobs = new java.util.ArrayList<>(page.size());
            for (User u : page) queue(jobs, quiz, a, u, collegeName, window, link, off);
            mail.queue("quiz-assigned", jobs);
        });
    }

    private void queue(List<Runnable> jobs, Quiz quiz, QuizAssignment a, User u, String collegeName, String window, String link, Set<Long> off) {
        if (!EmailService.isValidAddress(u.getEmail())) return;
        String name = SpecSupport.hasText(u.getFirstName()) ? u.getFirstName().trim() : u.getUsername();
        jobs.add(() -> notifications.send(NotificationCategory.QUIZ_ASSIGNED, u.getUserId(), off, new EmailRequest("quiz-assigned", Map.of("recipientName", name, "collegeName", collegeName,
                "quizTitle", quiz.getTitle(), "windowText", window, "quizLink", link),
                u.getEmail(), name, a.getOrganisationId(), a.getAssignedBy(), "assign:" + a.getId() + ":" + u.getUserId())));
    }

    static String windowText(Quiz quiz) {
        return ExamNotifications.windowText(quiz.getStartsAt(), quiz.getEndsAt());
    }

    // ---------------------------------------------------------------- helpers

    /** Teacher: their departments (a teacher's whole reach). College admin: unrestricted. */
    private record Scope(boolean teacher, Set<Long> departments) {
    }

    private Scope scope(QuizActor actor) {
        if (actor.manager()) return new Scope(false, Set.of());
        TenantContext ctx = TenantHolder.get();
        return new Scope(true, ctx == null ? Set.of() : ctx.teacherDepartmentIds());
    }

    private static void requireAssignable(QuizActor actor, Quiz quiz) {
        if (actor.kind() != QuizActor.Kind.COLLEGE || quiz.getVisibility() != QuizVisibility.ORGANISATION) {
            throw new ApiException(HttpStatus.CONFLICT, "QUIZ_NOT_ASSIGNABLE", "Only college quizzes shared with the college can be assigned.");
        }
        if (quiz.getStatus() == QuizStatus.ARCHIVED) {
            throw new ApiException(HttpStatus.CONFLICT, "QUIZ_ARCHIVED", "This quiz is archived. Restore it before assigning it.");
        }
    }

    private static Set<Long> distinct(List<Long> ids) {
        if (ids == null) return Set.of();
        Set<Long> out = new LinkedHashSet<>();
        for (Long id : ids) {
            if (id == null) throw new FieldValidationException("departmentIds", "Ids cannot be empty");
            out.add(id);
        }
        return out;
    }

    private boolean inScope(QuizAssignment a, Scope scope, long org) {
        if (a.getDepartmentId() != null) return scope.departments().contains(a.getDepartmentId());
        return memberships.findActiveStudents(org, List.of(a.getUserId())).stream()
                .anyMatch(m -> m.getDepartments().stream().anyMatch(d -> scope.departments().contains(d.getId())));
    }

    /** department in the teacher's departments, or a student who is in one of them. */
    private static Predicate inTeacherScope(Root<QuizAssignment> root, Subquery<Long> sub, jakarta.persistence.criteria.CriteriaBuilder cb,
                                            Scope scope, long org) {
        if (scope.departments().isEmpty()) return cb.disjunction();
        Root<Membership> m = sub.from(Membership.class);
        Join<Membership, Department> d = m.join("departments");
        sub.select(m.get("user").get("userId")).where(
                cb.equal(m.get("organisation").get("id"), org),
                cb.equal(m.get("role"), MembershipRole.STUDENT),
                cb.equal(m.get("status"), MembershipStatus.ACTIVE),
                d.get("id").in(scope.departments()));
        return cb.or(root.get("departmentId").in(scope.departments()), root.get("userId").in(sub));
    }

    /** Names, department names and student counts for a page of assignments, loaded in a few queries. */
    private List<QuizAssignmentView> toViews(List<QuizAssignment> rows) {
        if (rows.isEmpty()) return List.of();
        Set<Long> deptIds = rows.stream().map(QuizAssignment::getDepartmentId).filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        Map<Long, String> deptNames = new HashMap<>();
        if (!deptIds.isEmpty()) departments.findAllById(deptIds).forEach(d -> deptNames.put(d.getId(), d.getName()));
        Map<Long, Integer> counts = new HashMap<>();
        if (!deptIds.isEmpty()) for (Object[] r : memberships.countActiveStudentsByDepartment(deptIds)) counts.put((Long) r[0], ((Long) r[1]).intValue());
        List<Long> people = new ArrayList<>();
        for (QuizAssignment a : rows) {
            if (a.getUserId() != null) people.add(a.getUserId());
            people.add(a.getAssignedBy());
        }
        Map<Long, String> names = views.userNames(people);
        return rows.stream().map(a -> new QuizAssignmentView(a.getId(), a.getQuizId(),
                a.getDepartmentId() != null ? "DEPARTMENT" : "STUDENT", a.getDepartmentId(), deptNames.get(a.getDepartmentId()),
                a.getUserId(), names.get(a.getUserId()), a.getAssignedBy(), names.get(a.getAssignedBy()), a.getAssignedAt(),
                a.getDepartmentId() != null ? counts.getOrDefault(a.getDepartmentId(), 0) : 1)).toList();
    }
}
