package com.project.quizmasterbackend.email;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface DevMailboxAttachmentRepository extends JpaRepository<DevMailboxAttachment, Long> {

    List<DevMailboxAttachment> findByMailboxIdOrderByIdAsc(Long mailboxId);

    /** [filename, contentType, sizeBytes] without loading the bytes. */
    @Query("select a.filename, a.contentType, a.sizeBytes from DevMailboxAttachment a where a.mailboxId = :mailboxId order by a.id")
    List<Object[]> summariesOf(@Param("mailboxId") Long mailboxId);
}
