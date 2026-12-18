package com.project.quizmasterbackend.email;

/**
 * Extension point for the hourly clean-up job: any Spring bean implementing this runs once an hour
 * (for example "expire member imports and credentials" in piece 4b). Failures are logged and do not stop other tasks.
 */
public interface HourlyTask {

    String name();

    void run();
}
