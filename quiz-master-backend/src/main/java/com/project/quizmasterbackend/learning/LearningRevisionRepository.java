package com.project.quizmasterbackend.learning;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface LearningRevisionRepository extends JpaRepository<LearningRevision, Long> {

    Optional<LearningRevision> findByItemIdAndStatus(Long itemId, RevisionStatus status);

    List<LearningRevision> findByItemIdInAndStatus(Collection<Long> itemIds, RevisionStatus status);

    /** The most recent revision of the item, whatever happened to it (the author sees the reason when it was turned down). */
    Optional<LearningRevision> findFirstByItemIdOrderByIdDesc(Long itemId);
}
