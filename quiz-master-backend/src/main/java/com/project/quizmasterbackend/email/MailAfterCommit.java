package com.project.quizmasterbackend.email;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;

/**
 * Queues the mail of a business action only after that action has committed, in a transaction of its own, and never lets a mail problem
 * undo or fail the action: a student's submission, a published result or a confirmed payment must stand even when the mail system is down.
 * A failure is logged (type of the error only, never the recipient or the content) and the mail is simply not queued.
 * Called outside a transaction, the job runs at once. A rolled-back action sends nothing.
 */
@Component
public class MailAfterCommit {

    private static final Logger log = LoggerFactory.getLogger(MailAfterCommit.class);

    private final TransactionTemplate own;

    public MailAfterCommit(PlatformTransactionManager txManager) {
        this.own = new TransactionTemplate(txManager);
        this.own.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** Runs the jobs (each one queues one mail) after the surrounding transaction commits, all in one new transaction. */
    public void queue(String what, List<Runnable> jobs) {
        queue(what, jobs, null);
    }

    /**
     * Same, and when a job could not be queued {@code onFailure} runs afterwards in a transaction of its own (it must not throw; a problem
     * in it is only logged). The jobs that did get through stay queued: a caller that retries later relies on the dedupe keys to skip them.
     * It is how a job that marks its work as done (the exam reminders) takes the mark back when its mail did not make it.
     */
    public void queue(String what, List<Runnable> jobs, Runnable onFailure) {
        if (jobs == null || jobs.isEmpty()) return;
        List<Runnable> copy = List.copyOf(jobs);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    runNow(what, copy, onFailure);
                }
            });
        } else {
            runNow(what, copy, onFailure);
        }
    }

    public void queue(String what, Runnable job) {
        queue(what, List.of(job));
    }

    private void runNow(String what, List<Runnable> jobs, Runnable onFailure) {
        if (!tryAll(what, jobs) && onFailure != null) {
            try {
                own.executeWithoutResult(status -> onFailure.run());
            } catch (RuntimeException e) {
                log.warn("Follow-up of failed mail '{}' did not run: {}", what, e.getClass().getSimpleName());
            }
        }
    }

    /**
     * All jobs in one transaction (fast path). When any job fails, that transaction is rolled back (a failed repository call marks it so) and
     * every job is tried again in a transaction of its own, so one bad recipient cannot take the other mails of the same action with it.
     * Nothing of the failed first try was committed, and the dedupe keys keep a repeat harmless.
     *
     * @return true when every job was queued
     */
    private boolean tryAll(String what, List<Runnable> jobs) {
        try {
            own.executeWithoutResult(status -> jobs.forEach(Runnable::run));
            return true;
        } catch (RuntimeException e) {
            if (jobs.size() == 1) {
                log.warn("Mail '{}' was not queued: {}", what, e.getClass().getSimpleName());
                return false;
            }
        }
        boolean all = true;
        for (Runnable job : jobs) {
            try {
                own.executeWithoutResult(status -> job.run());
            } catch (RuntimeException e) {
                all = false;
                log.warn("Mail '{}' was not queued: {}", what, e.getClass().getSimpleName());
            }
        }
        return all;
    }
}
