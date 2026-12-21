package com.project.quizmasterbackend.email.provider;

import com.project.quizmasterbackend.email.DevMailboxAttachment;
import com.project.quizmasterbackend.email.DevMailboxAttachmentRepository;
import com.project.quizmasterbackend.email.DevMailboxMessage;
import com.project.quizmasterbackend.email.DevMailboxRepository;
import com.project.quizmasterbackend.email.EmailProvider;
import com.project.quizmasterbackend.email.MailProviderType;
import com.project.quizmasterbackend.email.OutgoingEmail;
import com.project.quizmasterbackend.email.SendResult;

/** DEV: never sends; stores the rendered email in dev_mailbox for the admin viewer. */
public class DevMailboxProvider implements EmailProvider {

    private final DevMailboxRepository mailbox;
    private final DevMailboxAttachmentRepository attachments;

    public DevMailboxProvider(DevMailboxRepository mailbox, DevMailboxAttachmentRepository attachments) {
        this.mailbox = mailbox;
        this.attachments = attachments;
    }

    @Override
    public MailProviderType type() {
        return MailProviderType.DEV;
    }

    @Override
    public SendResult send(OutgoingEmail email) {
        try {
            DevMailboxMessage m = new DevMailboxMessage();
            m.setOutboxId(email.outboxId());
            m.setToAddress(email.toAddress());
            m.setToName(email.toName());
            m.setFromAddress(email.fromAddress());
            m.setSubject(email.subject());
            m.setBodyText(email.bodyText());
            m.setBodyHtml(email.bodyHtml());
            DevMailboxMessage saved = mailbox.save(m);
            for (OutgoingEmail.Attachment a : email.attachments()) {
                DevMailboxAttachment f = new DevMailboxAttachment();
                f.setMailboxId(saved.getId());
                f.setFilename(a.filename());
                f.setContentType(a.contentType());
                f.setSizeBytes(a.content().length);
                f.setContent(a.content());
                attachments.save(f);
            }
            return SendResult.success("dev-" + saved.getId());
        } catch (RuntimeException e) {
            return SendResult.retryable("Dev mailbox could not store the email (" + e.getClass().getSimpleName() + ")");
        }
    }
}
