package com.project.quizmasterbackend.email;

import java.util.Optional;

/**
 * Builds the bytes of an attachment at send time from its reference (nothing is stored). Returns empty when the file no longer
 * applies (for example a revoked certificate); the email is then sent without it and still carries the link. Runs outside any
 * transaction, so an implementation opens its own short read transaction.
 */
public interface AttachmentRenderer {

    Optional<OutgoingEmail.Attachment> render(EmailAttachmentRef ref);

    /** Renders nothing (used where no attachments exist). */
    AttachmentRenderer NONE = ref -> Optional.empty();
}
