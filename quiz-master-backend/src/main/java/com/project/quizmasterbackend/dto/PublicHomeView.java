package com.project.quizmasterbackend.dto;

import java.util.List;

/** The three quiz rows of the home page (at most 8 each; an empty row is hidden by the page). */
public record PublicHomeView(List<PublicQuizCard> featured, List<PublicQuizCard> popular, List<PublicQuizCard> latest) {
}
