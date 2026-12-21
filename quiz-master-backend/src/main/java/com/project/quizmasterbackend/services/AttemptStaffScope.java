package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.models.Department;
import com.project.quizmasterbackend.models.Membership;
import com.project.quizmasterbackend.models.MembershipRole;
import com.project.quizmasterbackend.models.QuizAttempt;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.support.SpecSupport;
import com.project.quizmasterbackend.tenant.QuizActor;
import com.project.quizmasterbackend.tenant.QuizActors;
import com.project.quizmasterbackend.tenant.TenantContext;
import com.project.quizmasterbackend.tenant.TenantHolder;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Component;

import java.util.Set;

/**
 * Which attempts the signed-in staff member may see and mark, as one database filter (so lists, details, marking and
 * publishing all use the same rule): a college admin sees every attempt at the college's quizzes, a teacher only those of
 * students in the departments they teach, a creator the attempts at their workspace's quizzes, the platform admin those at
 * platform quizzes. Whatever falls outside is reported as a 404, never as a 403.
 */
@Component
public class AttemptStaffScope {

    /** departments: null = every student of the organisation; otherwise only students in these departments (empty = nobody). */
    public record Scope(QuizActor actor, Set<Long> departments) {
        public long organisationId() {
            return actor.organisationId();
        }
    }

    private final QuizActors actors;

    public AttemptStaffScope(QuizActors actors) {
        this.actors = actors;
    }

    /** The scope of the current request (403 for a student or a caller with no organisation). */
    public Scope current() {
        QuizActor actor = actors.current();
        Set<Long> departments = null;
        if (!actor.manager()) {
            TenantContext ctx = TenantHolder.get();
            departments = ctx == null ? Set.of() : ctx.teacherDepartmentIds();
        }
        return new Scope(actor, departments);
    }

    /** Attempts at quizzes of the scope's organisation, limited to the teacher's students when the scope has departments. */
    public Specification<QuizAttempt> visible(Scope scope) {
        return (root, query, cb) -> {
            Predicate inOrganisation = cb.equal(root.get("organisationId"), scope.organisationId());
            if (scope.departments() == null) return inOrganisation;
            if (scope.departments().isEmpty()) return cb.disjunction();
            Subquery<Long> sub = query.subquery(Long.class);
            Root<Membership> m = sub.from(Membership.class);
            Join<Membership, Department> d = m.join("departments");
            sub.select(m.get("user").<Long>get("userId")).where(
                    cb.equal(m.get("organisation").get("id"), scope.organisationId()),
                    cb.equal(m.get("role"), MembershipRole.STUDENT),
                    d.get("id").in(scope.departments()));
            return cb.and(inOrganisation, root.get("userId").in(sub));
        };
    }

    /** Attempts whose student matches the text (name, username, e-mail, or the college registration number). */
    public Specification<QuizAttempt> matching(String text, long organisationId) {
        return (root, query, cb) -> {
            String like = SpecSupport.containsPattern(text);
            Subquery<Long> byUser = query.subquery(Long.class);
            Root<User> u = byUser.from(User.class);
            byUser.select(u.<Long>get("userId")).where(cb.or(
                    SpecSupport.containsIgnoreCase(cb, u.get("username"), like),
                    SpecSupport.containsIgnoreCase(cb, u.get("email"), like),
                    SpecSupport.containsIgnoreCase(cb, u.get("firstName"), like),
                    SpecSupport.containsIgnoreCase(cb, u.get("lastName"), like)));
            Subquery<Long> byReg = query.subquery(Long.class);
            Root<Membership> m = byReg.from(Membership.class);
            byReg.select(m.get("user").<Long>get("userId")).where(
                    cb.equal(m.get("organisation").get("id"), organisationId),
                    SpecSupport.containsIgnoreCase(cb, m.get("registrationNo"), like));
            return cb.or(root.get("userId").in(byUser), root.get("userId").in(byReg));
        };
    }
}
