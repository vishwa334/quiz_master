package com.project.quizmasterbackend.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;

/**
 * What anyone with a verification code may see: that the document is genuine (VALID) or was withdrawn (REVOKED), the student's name,
 * the quiz, who issued it, the outcome and the date (YYYY-MM-DD). Nothing else: no username, e-mail, photo, answers or marks per question.
 * kind: RESULT or CERTIFICATE. result: "Pass", "Fail", or absent when the quiz has no pass marks. grade is absent when the quiz does not show grades.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record VerifyView(String kind, String status, String studentName, String quizTitle, String ownerName, String result,
                         String grade, BigDecimal percentage, String date) {
}
