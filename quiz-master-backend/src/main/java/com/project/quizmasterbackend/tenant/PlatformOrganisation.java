package com.project.quizmasterbackend.tenant;

import com.project.quizmasterbackend.models.OrganisationType;
import com.project.quizmasterbackend.repository.OrganisationRepository;
import org.springframework.stereotype.Component;

/** The id of the built-in PLATFORM organisation ("Quiz Master", seeded by V10). Looked up once and kept. */
@Component
public class PlatformOrganisation {

    private final OrganisationRepository organisations;
    private volatile Long id;

    public PlatformOrganisation(OrganisationRepository organisations) {
        this.organisations = organisations;
    }

    public long id() {
        Long cached = id;
        if (cached == null) {
            cached = organisations.findFirstByType(OrganisationType.PLATFORM)
                    .orElseThrow(() -> new IllegalStateException("The platform organisation is missing (migration V10)")).getId();
            id = cached;
        }
        return cached;
    }
}
