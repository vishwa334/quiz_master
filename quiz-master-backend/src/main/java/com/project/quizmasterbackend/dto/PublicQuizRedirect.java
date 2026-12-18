package com.project.quizmasterbackend.dto;

/** Answer for an old public quiz link: the browser should continue at /quiz/{redirectTo}. */
public record PublicQuizRedirect(String redirectTo) {
}
