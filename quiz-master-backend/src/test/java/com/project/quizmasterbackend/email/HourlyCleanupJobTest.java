package com.project.quizmasterbackend.email;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;

import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class HourlyCleanupJobTest {

    private static HourlyTask task(String name, Runnable body) {
        return new HourlyTask() {
            @Override public String name() { return name; }
            @Override public void run() { body.run(); }
        };
    }

    @Test
    void withNoTasksItDoesNothing() {
        var job = new HourlyCleanupJob(new DefaultListableBeanFactory().getBeanProvider(HourlyTask.class));
        assertThat(job.runAll()).isZero();
        job.run();
    }

    @Test
    void aFailingTaskDoesNotStopTheOthers() {
        var factory = new DefaultListableBeanFactory();
        AtomicInteger ran = new AtomicInteger();
        factory.registerSingleton("a", task("a", () -> { throw new IllegalStateException("boom"); }));
        factory.registerSingleton("b", task("b", ran::incrementAndGet));
        factory.registerSingleton("c", task("c", ran::incrementAndGet));
        var job = new HourlyCleanupJob(factory.getBeanProvider(HourlyTask.class));
        assertThat(job.runAll()).isEqualTo(2);
        assertThat(ran).hasValue(2);
    }
}
