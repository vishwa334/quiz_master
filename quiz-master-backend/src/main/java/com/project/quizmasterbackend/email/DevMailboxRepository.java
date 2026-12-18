package com.project.quizmasterbackend.email;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface DevMailboxRepository extends JpaRepository<DevMailboxMessage, Long>, JpaSpecificationExecutor<DevMailboxMessage> {
}
