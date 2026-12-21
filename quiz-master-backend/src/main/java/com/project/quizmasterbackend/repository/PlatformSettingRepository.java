package com.project.quizmasterbackend.repository;

import com.project.quizmasterbackend.models.PlatformSetting;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PlatformSettingRepository extends JpaRepository<PlatformSetting, String> {
}
