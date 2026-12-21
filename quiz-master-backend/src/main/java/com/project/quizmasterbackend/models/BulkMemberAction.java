package com.project.quizmasterbackend.models;

/** The actions of POST /api/org/members/bulk, each with the membership status it leads to and its audit action. */
public enum BulkMemberAction {
    APPROVE(MembershipStatus.ACTIVE, AuditAction.MEMBER_APPROVED),
    REJECT(MembershipStatus.REJECTED, AuditAction.MEMBER_REJECTED),
    SUSPEND(MembershipStatus.SUSPENDED, AuditAction.MEMBER_SUSPENDED),
    REACTIVATE(MembershipStatus.ACTIVE, AuditAction.MEMBER_REACTIVATED),
    REMOVE(MembershipStatus.REMOVED, AuditAction.MEMBER_REMOVED);

    private final MembershipStatus target;
    private final AuditAction auditAction;

    BulkMemberAction(MembershipStatus target, AuditAction auditAction) {
        this.target = target;
        this.auditAction = auditAction;
    }

    public MembershipStatus target() {
        return target;
    }

    public AuditAction auditAction() {
        return auditAction;
    }
}
