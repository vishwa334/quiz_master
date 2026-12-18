package com.project.quizmasterbackend.email;

import java.util.Map;

/**
 * What a caller hands to {@link EmailService#queue}.
 *
 * @param template       template name under templates/email/ (member-invite, import-finished, test-email, creator-welcome)
 * @param variables      values for the template's {{placeholders}}; HTML-escaped in the HTML body
 * @param toAddress      recipient address
 * @param toName         recipient display name (optional)
 * @param organisationId organisation the email belongs to (optional; lets that college see it in /api/org/emails)
 * @param createdBy      user id of the actor (optional)
 * @param dedupeKey      optional; queuing the same key twice creates only one email (for example "invite:42:7")
 */
public record EmailRequest(String template, Map<String, String> variables, String toAddress, String toName,
                           Long organisationId, Long createdBy, String dedupeKey) {

    public EmailRequest {
        variables = variables == null ? Map.of() : Map.copyOf(variables);
    }

    public static EmailRequest of(String template, String toAddress, String toName, Map<String, String> variables,
                                  Long organisationId, Long createdBy) {
        return new EmailRequest(template, variables, toAddress, toName, organisationId, createdBy, null);
    }
}
