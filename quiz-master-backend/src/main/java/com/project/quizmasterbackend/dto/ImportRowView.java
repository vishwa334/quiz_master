package com.project.quizmasterbackend.dto;

import com.project.quizmasterbackend.models.ImportRowOutcome;
import com.project.quizmasterbackend.models.ImportRowResult;

import java.util.Map;

/**
 * One CSV row as uploaded plus its validation. rowNo is the row in the spreadsheet (header = row 1). username is the one
 * given or, when the file left it blank, the one that will be generated. errors maps a column name to its message.
 */
public record ImportRowView(Long id, int rowNo, ImportRowOutcome outcome, ImportRowResult result, String role,
                            String firstName, String lastName, String email, String username, String departments,
                            String registrationNo, String phone, Map<String, String> errors) {
}
