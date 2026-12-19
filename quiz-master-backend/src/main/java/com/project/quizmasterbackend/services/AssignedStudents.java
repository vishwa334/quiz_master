package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.models.Membership;
import com.project.quizmasterbackend.models.QuizAssignment;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.repository.MembershipRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

/**
 * Walks the active students an assignment reaches, one page at a time (so memory stays flat for large departments): a direct student
 * assignment reaches that student, a department assignment reaches the department's active students (by user id, 500 a page).
 * Call inside a transaction.
 */
@Component
public class AssignedStudents {

    public static final int PAGE = 500;

    private final MembershipRepository memberships;

    public AssignedStudents(MembershipRepository memberships) {
        this.memberships = memberships;
    }

    /** Calls {@code pages} with each assignment and each page (at most 500) of its active students. A student reached by two assignments appears in both. */
    public void forEachPage(List<QuizAssignment> assignments, BiConsumer<QuizAssignment, List<User>> pages) {
        for (QuizAssignment a : assignments) {
            if (a.getUserId() != null) {
                List<User> one = memberships.findActiveStudents(a.getOrganisationId(), List.of(a.getUserId())).stream()
                        .map(Membership::getUser).filter(User::isActive).limit(1).toList();
                if (!one.isEmpty()) pages.accept(a, one);
            } else {
                long after = 0;
                while (true) {
                    List<User> page = memberships.findActiveStudentsOfDepartment(a.getDepartmentId(), a.getOrganisationId(), after, PageRequest.of(0, PAGE));
                    if (!page.isEmpty()) pages.accept(a, new ArrayList<>(page));
                    if (page.size() < PAGE) break;
                    after = page.get(page.size() - 1).getUserId();
                }
            }
        }
    }
}
