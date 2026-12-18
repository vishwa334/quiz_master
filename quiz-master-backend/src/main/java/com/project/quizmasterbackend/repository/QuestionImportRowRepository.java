package com.project.quizmasterbackend.repository;

import com.project.quizmasterbackend.models.ImportRowOutcome;
import com.project.quizmasterbackend.models.QuestionImportRow;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface QuestionImportRowRepository extends JpaRepository<QuestionImportRow, Long> {

    /** File order (ascending id): the rows after the cursor. Pass limit+1 in the Pageable to detect a next page. */
    @Query("select r from QuestionImportRow r where r.importId = :importId and r.id > :after order by r.id")
    List<QuestionImportRow> pageAfter(@Param("importId") long importId, @Param("after") long after, Pageable page);

    @Query("select r from QuestionImportRow r where r.importId = :importId and r.outcome = :outcome and r.id > :after order by r.id")
    List<QuestionImportRow> pageAfterWithOutcome(@Param("importId") long importId, @Param("outcome") ImportRowOutcome outcome,
                                                 @Param("after") long after, Pageable page);

    List<QuestionImportRow> findByImportIdOrderByRowNo(Long importId);

    List<QuestionImportRow> findByImportIdAndOutcomeOrderByRowNo(Long importId, ImportRowOutcome outcome);
}
