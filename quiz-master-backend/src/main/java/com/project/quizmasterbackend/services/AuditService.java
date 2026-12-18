package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.dto.AuditView;
import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.models.AuditAction;
import com.project.quizmasterbackend.models.AuditLog;
import com.project.quizmasterbackend.repository.AuditLogRepository;
import com.project.quizmasterbackend.support.CursorPaging;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/** Writes audit rows inside the caller's transaction (same commit as the change) and reads them back. */
@Service
public class AuditService {

    static final int MAX_DETAILS = 1000;

    private final AuditLogRepository repository;

    public AuditService(AuditLogRepository repository) {
        this.repository = repository;
    }

    /** MANDATORY: an audit row can only be written together with the change it describes. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(Long actorUserId, Long organisationId, AuditAction action, String targetType, Long targetId, String details) {
        AuditLog row = new AuditLog();
        row.setActorUserId(actorUserId);
        row.setOrganisationId(organisationId);
        row.setAction(action.name());
        row.setTargetType(targetType);
        row.setTargetId(targetId);
        row.setDetails(details == null ? null : details.length() > MAX_DETAILS ? details.substring(0, MAX_DETAILS) : details);
        repository.save(row);
    }

    /** organisationId and action are optional filters (platform admin); the college view always passes its own organisation. */
    @Transactional(readOnly = true)
    public CursorPage<AuditView> page(Long organisationId, String action, Long cursor, int limit) {
        Specification<AuditLog> spec = (root, query, cb) -> {
            List<jakarta.persistence.criteria.Predicate> p = new ArrayList<>();
            if (organisationId != null) p.add(cb.equal(root.get("organisationId"), organisationId));
            if (action != null && !action.isBlank()) p.add(cb.equal(root.get("action"), action.trim().toUpperCase()));
            return cb.and(p.toArray(new jakarta.persistence.criteria.Predicate[0]));
        };
        List<AuditLog> rows = CursorPaging.fetch(repository, spec, cursor, limit);
        return CursorPaging.page(rows, limit, AuditLog::getId, list -> list.stream().map(AuditView::from).toList());
    }
}
