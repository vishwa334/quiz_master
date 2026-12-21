package com.project.quizmasterbackend.email;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Phase 14c guard: no code outside the email package queues a mail straight inside the caller's transaction. Every call of
 * {@code emails.queue(...)}, {@code emails.queueSkipped(...)} or {@code notifications.send(...)} must sit in a lambda that is handed to
 * {@link MailAfterCommit} (the lambda is what runs after the commit, in a transaction of its own). A new direct call fails this test.
 */
class NoDirectMailQueueTest {

    private static final Path MAIN = Path.of("src/main/java");

    /** A call that puts a mail into the outbox. */
    private static final Pattern CALL = Pattern.compile("\\b(emails|emailService|notifications)\\.(queue|queueSkipped|send)\\(");

    /** The email package itself: the service that does the insert, and the notification wrapper that decides skipped or queued. */
    private static final List<String> INSIDE_THE_MAIL_SYSTEM = List.of("email/EmailService.java", "email/NotificationService.java");

    /** The platform admin's "send me a test email": the admin asked for exactly this one mail and needs its id and its failure in the answer. */
    private static final String EXPLICIT = "email/EmailAdminService.java";

    @Test
    void everyMailQueuedByAnActionIsQueuedAfterItsCommit() throws IOException {
        List<String> direct = new ArrayList<>();
        int checked = 0;
        int explicit = 0;
        try (Stream<Path> files = Files.walk(MAIN)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                String rel = MAIN.relativize(file).toString().replace('\\', '/').replace("com/project/quizmasterbackend/", "");
                if (INSIDE_THE_MAIL_SYSTEM.contains(rel)) continue;
                String text = Files.readString(file);
                Matcher m = CALL.matcher(text);
                while (m.find()) {
                    if (inComment(text, m.start())) continue;
                    if (rel.equals(EXPLICIT)) {
                        explicit++;
                        continue;
                    }
                    checked++;
                    String statementStart = text.substring(startOfStatement(text, m.start()), m.start());
                    boolean afterCommit = statementStart.contains("() ->") && text.contains("MailAfterCommit");
                    if (!afterCommit) direct.add(rel + ":" + lineOf(text, m.start()));
                }
            }
        }
        assertThat(direct).as("mail queued directly inside a transaction (wrap it in MailAfterCommit.queue)").isEmpty();
        assertThat(checked).as("the scan must find the known call sites").isGreaterThanOrEqualTo(25);
        assertThat(explicit).as("only the admin's test email is queued directly").isEqualTo(1);
    }

    @Test
    void theScanSeesADirectCall() {
        String direct = "void a() {\n    emails.queue(new EmailRequest(\"x\"));\n}";
        Matcher m = CALL.matcher(direct);
        assertThat(m.find()).isTrue();
        assertThat(direct.substring(startOfStatement(direct, m.start()), m.start())).doesNotContain("() ->");
        String wrapped = "void a() {\n    mail.queue(\"x\", () -> emails.queue(new EmailRequest(\"x\")));\n}";
        m = CALL.matcher(wrapped);
        assertThat(m.find()).isTrue();
        assertThat(wrapped.substring(startOfStatement(wrapped, m.start()), m.start())).contains("() ->");
    }

    private static int startOfStatement(String text, int from) {
        int i = from - 1;
        while (i >= 0) {
            char c = text.charAt(i);
            if (c == ';' || c == '{' || c == '}') break;
            i--;
        }
        return i + 1;
    }

    private static boolean inComment(String text, int at) {
        int lineStart = text.lastIndexOf('\n', at) + 1;
        String before = text.substring(lineStart, at).stripLeading();
        return before.startsWith("*") || before.startsWith("//") || before.startsWith("/*");
    }

    private static int lineOf(String text, int at) {
        int line = 1;
        for (int i = 0; i < at; i++) if (text.charAt(i) == '\n') line++;
        return line;
    }
}
