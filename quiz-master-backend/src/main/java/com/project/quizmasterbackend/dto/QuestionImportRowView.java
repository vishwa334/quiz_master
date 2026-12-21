package com.project.quizmasterbackend.dto;

import com.project.quizmasterbackend.models.ImportRowOutcome;
import com.project.quizmasterbackend.models.ImportRowResult;

import java.util.Map;

/** One CSV row as uploaded (column name to text) with its validation: errors maps a column name to its message. */
public record QuestionImportRowView(Long id, int rowNo, ImportRowOutcome outcome, ImportRowResult result,
                                    Map<String, String> cells, Map<String, String> errors) {
}
