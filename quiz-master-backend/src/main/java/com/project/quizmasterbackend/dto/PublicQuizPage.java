package com.project.quizmasterbackend.dto;

import java.util.List;

/** One page of public quizzes. nextCursor is opaque: pass it back unchanged as "cursor"; null means no more. */
public record PublicQuizPage(List<PublicQuizCard> items, String nextCursor) {
}
