package com.project.quizmasterbackend.models;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** One CSV data row: the cells as uploaded (JSON), the validation outcome and, once committed, what was done. */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "member_import_row")
public class MemberImportRow {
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

    @Enumerated(EnumType.STRING)
    private ImportRowResult result;

    /** JSON object: canonical column name to the trimmed cell text as uploaded. */
    @Column(nullable = false)
    private String payload;

    /** JSON object: column name to message; null when the row has no errors. */
    private String errors;

    @Column(name = "generated_username")
    private String generatedUsername;
}
