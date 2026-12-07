package com.cani.dto.admin.config;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SystemConfigAuditDto {
    private UUID auditId;
    private UUID configId;
    private String key;
    private String oldValue;
    private String newValue;
    private UUID actorId;
    private String actorName;
    private String actorEmail;
    private Instant createdAt;
}
