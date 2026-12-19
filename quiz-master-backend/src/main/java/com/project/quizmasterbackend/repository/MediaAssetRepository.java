package com.project.quizmasterbackend.repository;

import com.project.quizmasterbackend.models.MediaAsset;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.Optional;

public interface MediaAssetRepository extends JpaRepository<MediaAsset, Long>, JpaSpecificationExecutor<MediaAsset> {

    /** All bytes stored for the organisation (every purpose): the college media quota counts this. */
    @org.springframework.data.jpa.repository.Query("select coalesce(sum(a.sizeBytes), 0) from MediaAsset a where a.organisationId = :organisationId")
    long totalBytesOfOrganisation(@org.springframework.data.repository.query.Param("organisationId") Long organisationId);

    Optional<MediaAsset> findByStorageKey(String storageKey);

    boolean existsByStorageKey(String storageKey);

    /** True when the key is an image owned by that creator workspace. */
    boolean existsByStorageKeyAndOrganisationId(String storageKey, Long organisationId);
}
