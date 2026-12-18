package com.project.quizmasterbackend.dto;

/** Answer for an old public link: the browser should continue at /creator/{redirectTo}. */
public record PublicCreatorRedirect(String redirectTo) {
}
