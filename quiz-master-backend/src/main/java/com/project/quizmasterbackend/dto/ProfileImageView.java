package com.project.quizmasterbackend.dto;

/** The address of a profile photo or college logo after an upload or a removal (null url = none, the web app shows initials or the Quiz Master logo). */
public record ProfileImageView(String url) {
}
