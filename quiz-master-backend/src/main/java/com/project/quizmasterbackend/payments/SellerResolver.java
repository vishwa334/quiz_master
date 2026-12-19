package com.project.quizmasterbackend.payments;

import com.project.quizmasterbackend.models.Membership;
import com.project.quizmasterbackend.models.OrganisationType;
import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.repository.MembershipRepository;
import com.project.quizmasterbackend.repository.OrganisationRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** Who is paid for a quiz: the individual creator who owns it, or the platform (no seller). Colleges never sell. */
@Component
public class SellerResolver {

    public enum Kind { PLATFORM, CREATOR, COLLEGE }

    /** userId is the creator's user id (null for the platform and for a college). */
    public record Seller(Kind kind, Long userId) {
    }

    private final OrganisationRepository organisations;
    private final MembershipRepository memberships;

    public SellerResolver(OrganisationRepository organisations, MembershipRepository memberships) {
        this.organisations = organisations;
        this.memberships = memberships;
    }

    @Transactional(readOnly = true)
    public Seller of(Quiz quiz) {
        OrganisationType type = organisations.findById(quiz.getOwnerOrganisationId()).map(o -> o.getType()).orElse(OrganisationType.COLLEGE);
        return switch (type) {
            case PLATFORM -> new Seller(Kind.PLATFORM, null);
            case COLLEGE -> new Seller(Kind.COLLEGE, null);
            case INDIVIDUAL -> {
                List<Membership> owners = memberships.findCreatorOwners(List.of(quiz.getOwnerOrganisationId()));
                yield owners.isEmpty() ? new Seller(Kind.PLATFORM, null) : new Seller(Kind.CREATOR, owners.get(0).getUser().getUserId());
            }
        };
    }
}
