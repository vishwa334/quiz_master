package com.project.quizmasterbackend.repository;

import com.project.quizmasterbackend.models.MemberImportCredential;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface MemberImportCredentialRepository extends JpaRepository<MemberImportCredential, Long> {

    List<MemberImportCredential> findByImportIdOrderByRowNo(Long importId);

    @Modifying
    @Query("delete from MemberImportCredential c where c.importId = :importId")
    int deleteByImport(@Param("importId") long importId);

    @Modifying
    @Query("delete from MemberImportCredential c where c.importId in :ids")
    int deleteByImports(@Param("ids") Collection<Long> ids);
}
