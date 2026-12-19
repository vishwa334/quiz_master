package com.project.quizmasterbackend.payments;

import com.project.quizmasterbackend.models.CreatorProfile;
import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.repository.CreatorProfileRepository;
import com.project.quizmasterbackend.repository.OrganisationRepository;
import org.springframework.stereotype.Component;

/** The name a buyer sees as the seller: the creator's display name, or "Quiz Master" for the platform's own quizzes. */
@Component
public class SellerNames {

    private final CreatorProfileRepository profiles;
    private final OrganisationRepository organisations;

    public SellerNames(CreatorProfileRepository profiles, OrganisationRepository organisations) {
        this.profiles = profiles;
        this.organisations = organisations;
    }

    public String nameFor(Quiz quiz, Long sellerUserId) {
        if (sellerUserId == null) return "Quiz Master";
        return profiles.findById(quiz.getOwnerOrganisationId()).map(CreatorProfile::getDisplayName)
                .orElseGet(() -> organisations.findById(quiz.getOwnerOrganisationId()).map(o -> o.getName()).orElse("Quiz Master"));
    }
}
