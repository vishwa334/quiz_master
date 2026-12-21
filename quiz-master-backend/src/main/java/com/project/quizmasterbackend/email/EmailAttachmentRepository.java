package com.project.quizmasterbackend.email;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface EmailAttachmentRepository extends JpaRepository<EmailAttachment, Long> {

    List<EmailAttachment> findByOutboxIdInOrderByIdAsc(Collection<Long> outboxIds);

    List<EmailAttachment> findByOutboxIdOrderByIdAsc(Long outboxId);
}
