package com.project.quizmasterbackend.models;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** One CSV data row: the cells as uploaded (JSON), the validation outcome (VALID or ERROR) and, once committed, what was done. */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "question_import_row")
public class QuestionImportRow {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "import_id", nullable = false)
    private Long importId;

    @Column(name = "row_no", nullable = false)
    private int rowNo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ImportRowOutcome outcome;

    /** CREATED or SKIPPED after commit. */
    @Enumerated(EnumType.STRING)
    private ImportRowResult result;

    @Column(nullable = false)
    private String payload;

    @Column
    private String errors;
}
