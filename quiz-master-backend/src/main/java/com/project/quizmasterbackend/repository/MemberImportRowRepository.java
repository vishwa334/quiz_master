package com.project.quizmasterbackend.repository;

import com.project.quizmasterbackend.models.ImportRowOutcome;
import com.project.quizmasterbackend.models.MemberImportRow;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface MemberImportRowRepository extends JpaRepository<MemberImportRow, Long> {

    /** File order (ascending id): the rows after the cursor. Pass limit+1 in the Pageable to detect a next page. */
    @Query("select r from MemberImportRow r where r.importId = :importId and r.id > :after order by r.id")
    List<MemberImportRow> pageAfter(@Param("importId") long importId, @Param("after") long after, Pageable page);

    @Query("select r from MemberImportRow r where r.importId = :importId and r.outcome = :outcome and r.id > :after order by r.id")
    List<MemberImportRow> pageAfterWithOutcome(@Param("importId") long importId, @Param("outcome") ImportRowOutcome outcome,
                                               @Param("after") long after, Pageable page);

    /** All rows of an import in file order (commit, errors.csv). */
    List<MemberImportRow> findByImportIdOrderByRowNo(Long importId);

    List<MemberImportRow> findByImportIdAndOutcomeOrderByRowNo(Long importId, ImportRowOutcome outcome);
}
