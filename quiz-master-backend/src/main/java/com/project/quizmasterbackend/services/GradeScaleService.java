package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.dto.GradeScaleRequest;
import com.project.quizmasterbackend.dto.GradeScaleView;
import com.project.quizmasterbackend.exceptions.ApiException;
import com.project.quizmasterbackend.models.AuditAction;
import com.project.quizmasterbackend.models.GradeBand;
import com.project.quizmasterbackend.models.GradeScale;
import com.project.quizmasterbackend.repository.GradeScaleRepository;
import com.project.quizmasterbackend.support.GradeRules;
import com.project.quizmasterbackend.tenant.QuizActor;
import com.project.quizmasterbackend.tenant.QuizActors;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

/**
 * Grade scales. Every organisation (college, creator workspace, the platform's own quizzes) has the platform default until its
 * owner changes it; the platform admin edits the default itself. A published result keeps the grade it got when it was
 * published, so changing a scale never changes an old result. Every change is audited.
 */
@Service
public class GradeScaleService {

    private final GradeScaleRepository scales;
    private final QuizActors actors;
    private final AuditService audit;

    public GradeScaleService(GradeScaleRepository scales, QuizActors actors, AuditService audit) {
        this.scales = scales;
        this.actors = actors;
        this.audit = audit;
    }

    // ---------------------------------------------------------------- the scale applied to an organisation's quizzes

    /** The bands in force for an organisation: its own, else the platform default. */
    @Transactional(readOnly = true)
    public List<GradeBand> bandsFor(long organisationId) {
        return scales.findByOrganisationId(organisationId).map(GradeScale::getBands).orElseGet(this::defaultBands);
    }

    private List<GradeBand> defaultBands() {
        return scales.findDefault().map(GradeScale::getBands).orElse(GradeRules.DEFAULT_BANDS);
    }

    // ---------------------------------------------------------------- the caller's own organisation

    /** The scale of the caller's organisation (college admin, creator, or the platform admin for the platform's quizzes). */
    @Transactional(readOnly = true)
    public GradeScaleView mine() {
        QuizActor actor = manager();
        return scales.findByOrganisationId(actor.organisationId()).map(g -> view(g, false)).orElseGet(() -> defaultView(true));
    }

    @Transactional
    public GradeScaleView update(GradeScaleRequest req) {
        QuizActor actor = manager();
        List<GradeBand> bands = GradeRules.require(req == null ? null : req.bands());
        GradeScale g = scales.findByOrganisationId(actor.organisationId()).orElseGet(() -> {
            GradeScale n = new GradeScale();
            n.setOrganisationId(actor.organisationId());
            return n;
        });
        save(g, bands, actor.author());
        audit.record(actor.author(), actor.organisationId(), AuditAction.GRADE_SCALE_UPDATED, "GRADE_SCALE", g.getId(), describe(bands));
        return view(g, false);
    }

    /** Removes the organisation's own scale: the platform default applies again. Results already published keep their grades. */
    @Transactional
    public GradeScaleView reset() {
        QuizActor actor = manager();
        GradeScale g = scales.findByOrganisationId(actor.organisationId()).orElse(null);
        if (g != null) {
            scales.delete(g);
            audit.record(actor.author(), actor.organisationId(), AuditAction.GRADE_SCALE_RESET, "GRADE_SCALE", g.getId(), "back to the platform default");
        }
        return defaultView(true);
    }

    // ---------------------------------------------------------------- the platform default (platform admin)

    @Transactional(readOnly = true)
    public GradeScaleView platformDefault() {
        return defaultView(false);
    }

    @Transactional
    public GradeScaleView updateDefault(GradeScaleRequest req) {
        QuizActor actor = actors.platform();
        List<GradeBand> bands = GradeRules.require(req == null ? null : req.bands());
        GradeScale g = scales.findDefault().orElseGet(GradeScale::new);
        save(g, bands, actor.author());
        audit.record(actor.author(), null, AuditAction.GRADE_SCALE_UPDATED, "GRADE_SCALE", g.getId(), "platform default: " + describe(bands));
        return view(g, false);
    }

    // ---------------------------------------------------------------- helpers

    private void save(GradeScale g, List<GradeBand> bands, Long by) {
        g.setBands(bands);
        g.setUpdatedBy(by);
        g.setUpdatedAt(Instant.now());
        scales.saveAndFlush(g);
    }

    /** Only the people who run an organisation change its scale: a college admin, a creator, the platform admin (a teacher or student gets 403). */
    private QuizActor manager() {
        QuizActor actor = actors.current();
        if (!actor.manager()) throw new AccessDeniedException("Only the college admin changes the grade scale");
        return actor;
    }

    private GradeScaleView view(GradeScale g, boolean usingDefault) {
        return new GradeScaleView(g.getBands(), usingDefault, g.getUpdatedAt(), g.getUpdatedBy());
    }

    private GradeScaleView defaultView(boolean usingDefault) {
        GradeScale d = scales.findDefault().orElse(null);
        if (d == null) throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "GRADE_SCALE_MISSING", "The default grade scale is missing");
        return view(d, usingDefault);
    }

    private static String describe(List<GradeBand> bands) {
        StringBuilder b = new StringBuilder();
        for (GradeBand band : bands) {
            if (b.length() > 0) b.append(", ");
            b.append(band.grade()).append(">=").append(band.minPercent().stripTrailingZeros().toPlainString());
        }
        return b.toString();
    }
}
