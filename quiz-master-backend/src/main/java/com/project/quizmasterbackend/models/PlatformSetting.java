package com.project.quizmasterbackend.models;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** One platform-wide setting (key and text value). Typed access is in PlatformSettings. */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "platform_setting")
public class PlatformSetting {
    @Id
    @Column(name = "setting_key")
    private String key;

    @Column(name = "setting_value", nullable = false)
    private String value;

    @Column(name = "updated_by")
    private Long updatedBy;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();
}
