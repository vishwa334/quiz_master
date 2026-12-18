package com.project.quizmasterbackend.email.provider;

import com.project.quizmasterbackend.email.DevMailboxMessage;
import com.project.quizmasterbackend.email.DevMailboxRepository;
import com.project.quizmasterbackend.email.EmailProvider;
import com.project.quizmasterbackend.email.MailProviderType;
import com.project.quizmasterbackend.email.OutgoingEmail;
import com.project.quizmasterbackend.email.SendResult;

/** DEV: never sends; stores the rendered email in dev_mailbox for the admin viewer. */
public class DevMailboxProvider implements EmailProvider {

    private final DevMailboxRepository mailbox;

    public DevMailboxProvider(DevMailboxRepository mailbox) {
        this.mailbox = mailbox;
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
            return SendResult.success("dev-" + mailbox.save(m).getId());
        } catch (RuntimeException e) {
            return SendResult.retryable("Dev mailbox could not store the email (" + e.getClass().getSimpleName() + ")");
        }
    }
}
