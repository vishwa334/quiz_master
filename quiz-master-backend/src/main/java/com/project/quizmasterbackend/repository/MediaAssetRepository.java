package com.project.quizmasterbackend.repository;

import com.project.quizmasterbackend.models.MediaAsset;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.Optional;

public interface MediaAssetRepository extends JpaRepository<MediaAsset, Long>, JpaSpecificationExecutor<MediaAsset> {

    Optional<MediaAsset> findByStorageKey(String storageKey);

    boolean existsByStorageKey(String storageKey);

    /** True when the key is an image owned by that creator workspace. */
    boolean existsByStorageKeyAndOrganisationId(String storageKey, Long organisationId);
}
