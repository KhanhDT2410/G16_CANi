package com.cani.service;

import com.cani.dto.admin.config.BulkUpdateSystemConfigRequestDto;
import com.cani.dto.admin.config.BulkUpdateSystemConfigRequestDto.ConfigItem;
import com.cani.dto.admin.config.SystemConfigAuditDto;
import com.cani.dto.admin.config.SystemConfigResponseDto;
import com.cani.dto.admin.config.UpdateSystemConfigRequestDto;
import com.cani.entity.AuditLog;
import com.cani.entity.SystemConfig;
import com.cani.entity.User;
import com.cani.exception.BadRequestException;
import com.cani.exception.ResourceNotFoundException;
import com.cani.repository.AuditLogRepository;
import com.cani.repository.SystemConfigRepository;
import com.cani.repository.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SystemConfigService {

    private final SystemConfigRepository systemConfigRepository;
    private final AuditLogService auditLogService;
    private final ObjectMapper objectMapper;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private AuditLogRepository auditLogRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private UserRepository userRepository;

    /**
     * Lấy toàn bộ danh sách các tham số cấu hình toàn sàn, sắp xếp theo tên key.
     */
    public List<SystemConfigResponseDto> getAllConfigs() {
        return systemConfigRepository.findAllByOrderByKeyAsc()
                .stream()
                .map(this::toResponseDto)
                .toList();
    }

    /**
     * Lấy thông tin chi tiết của 1 tham số cấu hình theo key.
     */
    public SystemConfigResponseDto getConfigByKey(String key) {
        SystemConfig config = systemConfigRepository.findByKey(key)
                .orElseThrow(() -> new ResourceNotFoundException("Cấu hình hệ thống", "key", key));
        return toResponseDto(config);
    }

    /**
     * Cập nhật giá trị một tham số cấu hình đơn lẻ và ghi nhận Audit Log.
     */
    @Transactional
    public SystemConfigResponseDto updateConfig(String key, UpdateSystemConfigRequestDto request, UUID adminUserId) {
        SystemConfig config = systemConfigRepository.findByKey(key)
                .orElseThrow(() -> new ResourceNotFoundException("Cấu hình hệ thống", "key", key));

        String oldValue = config.getValue();
        String oldDescription = config.getDescription();
        String newValue = validateConfigValue(key, oldValue, request.getValue());

        config.setValue(newValue);
        if (request.getDescription() != null) {
            config.setDescription(request.getDescription());
        }
        config.setUpdatedBy(adminUserId);

        SystemConfig savedConfig = systemConfigRepository.save(config);

        log.info("Admin {} đã cập nhật cấu hình [key={}] từ '{}' thành '{}'",
                adminUserId, key, oldValue, savedConfig.getValue());

        recordConfigAuditLog(
                adminUserId,
                savedConfig.getConfigId(),
                key,
                oldValue,
                oldDescription,
                savedConfig.getValue(),
                savedConfig.getDescription()
        );

        return toResponseDto(savedConfig);
    }

    /**
     * Cập nhật hàng loạt nhiều tham số cấu hình cùng lúc trong một transaction.
     */
    @Transactional
    public List<SystemConfigResponseDto> bulkUpdateConfigs(BulkUpdateSystemConfigRequestDto request, UUID adminUserId) {
        if (request == null || request.isEmpty()) {
            throw new BadRequestException("Danh sách cấu hình cập nhật không được để trống");
        }

        Map<String, ConfigItem> updates = request.getNormalizedConfigItems();

        // 1. Kiểm tra tính hợp lệ: Toàn bộ key phải tồn tại trong hệ thống trước khi cập nhật
        List<SystemConfig> configsToUpdate = new ArrayList<>();
        for (String key : updates.keySet()) {
            SystemConfig config = systemConfigRepository.findByKey(key)
                    .orElseThrow(() -> new ResourceNotFoundException("Cấu hình hệ thống", "key", key));
            ConfigItem item = updates.get(key);
            validateConfigValue(key, config.getValue(), item.getValue());
            configsToUpdate.add(config);
        }

        // 2. Thực hiện cập nhật và ghi nhận Audit Log cho từng cấu hình
        List<SystemConfigResponseDto> responseDtos = new ArrayList<>();
        for (SystemConfig config : configsToUpdate) {
            ConfigItem item = updates.get(config.getKey());
            String oldValue = config.getValue();
            String oldDescription = config.getDescription();

            config.setValue(item.getValue().trim());
            if (item.getDescription() != null) {
                config.setDescription(item.getDescription());
            }
            config.setUpdatedBy(adminUserId);

            SystemConfig savedConfig = systemConfigRepository.save(config);

            recordConfigAuditLog(
                    adminUserId,
                    savedConfig.getConfigId(),
                    savedConfig.getKey(),
                    oldValue,
                    oldDescription,
                    savedConfig.getValue(),
                    savedConfig.getDescription()
            );

            responseDtos.add(toResponseDto(savedConfig));
        }

        log.info(
                "Admin {} đã cập nhật hàng loạt {} tham số cấu hình hệ thống",
                adminUserId,
                responseDtos.size()
        );
        return responseDtos;
    }

    /**
     * Lấy lịch sử kiểm toán (Audit History) cho các thay đổi cấu hình hệ thống (có thể lọc theo key).
     */
    public List<SystemConfigAuditDto> getAuditHistory(String filterKey) {
        if (auditLogRepository == null) {
            return List.of();
        }
        List<AuditLog> logs = auditLogRepository.findTop100ByEntityTypeOrderByCreatedAtDesc("SYSTEM_CONFIG");
        if (logs == null || logs.isEmpty()) {
            return List.of();
        }

        Set<UUID> actorIds = new HashSet<>();
        for (AuditLog logEntry : logs) {
            if (logEntry.getUserId() != null) {
                actorIds.add(logEntry.getUserId());
            }
        }
        Map<UUID, User> actorMap = new HashMap<>();
        if (userRepository != null && !actorIds.isEmpty()) {
            userRepository.findAllById(actorIds).forEach(u -> actorMap.put(u.getUserId(), u));
        }

        String normalizedFilter = (filterKey != null && !filterKey.isBlank()) ? filterKey.trim().toLowerCase() : "";
        List<SystemConfigAuditDto> results = new ArrayList<>();

        for (AuditLog entry : logs) {
            String cfgKey = null;
            String oldVal = null;
            String newVal = null;
            try {
                if (entry.getOldValues() != null && !entry.getOldValues().isBlank()) {
                    JsonNode oldNode = objectMapper.readTree(entry.getOldValues());
                    if (oldNode.has("key") && !oldNode.get("key").isNull()) {
                        cfgKey = oldNode.get("key").asText();
                    }
                    if (oldNode.has("value") && !oldNode.get("value").isNull()) {
                        oldVal = oldNode.get("value").asText();
                    }
                }
                if (entry.getNewValues() != null && !entry.getNewValues().isBlank()) {
                    JsonNode newNode = objectMapper.readTree(entry.getNewValues());
                    if (cfgKey == null && newNode.has("key") && !newNode.get("key").isNull()) {
                        cfgKey = newNode.get("key").asText();
                    }
                    if (newNode.has("value") && !newNode.get("value").isNull()) {
                        newVal = newNode.get("value").asText();
                    }
                }
            } catch (Exception ignored) {
            }

            if (!normalizedFilter.isEmpty() && (cfgKey == null || !cfgKey.toLowerCase().contains(normalizedFilter))) {
                continue;
            }

            User actor = entry.getUserId() != null ? actorMap.get(entry.getUserId()) : null;
            results.add(SystemConfigAuditDto.builder()
                    .auditId(entry.getAuditId())
                    .configId(entry.getEntityId())
                    .key(cfgKey != null ? cfgKey : "—")
                    .oldValue(oldVal != null ? oldVal : "—")
                    .newValue(newVal != null ? newVal : "—")
                    .actorId(entry.getUserId())
                    .actorName(actor != null ? actor.getFullName() : "Quản trị viên hệ thống")
                    .actorEmail(actor != null ? actor.getEmail() : null)
                    .createdAt(entry.getCreatedAt())
                    .build());
        }
        return results;
    }

    /**
     * Chuyển đổi Entity sang Response DTO.
     */
    public SystemConfigResponseDto toResponseDto(SystemConfig entity) {
        return SystemConfigResponseDto.builder()
                .id(entity.getConfigId())
                .key(entity.getKey())
                .value(entity.getValue())
                .description(entity.getDescription())
                .updatedAt(entity.getUpdatedAt())
                .updatedBy(entity.getUpdatedBy())
                .build();
    }

    /**
     * Kiểm tra giá trị mới khớp với kiểu dữ liệu hiện tại của cấu hình (số / boolean / chuỗi không rỗng).
     */
    private String validateConfigValue(String key, String oldValue, String newValue) {
        if (newValue == null || newValue.isBlank()) {
            throw new BadRequestException("Giá trị cấu hình [" + key + "] không được để trống");
        }
        String trimmedNew = newValue.trim();
        if (oldValue != null) {
            String trimmedOld = oldValue.trim();
            if ("true".equalsIgnoreCase(trimmedOld) || "false".equalsIgnoreCase(trimmedOld)) {
                if (!"true".equalsIgnoreCase(trimmedNew) && !"false".equalsIgnoreCase(trimmedNew)) {
                    throw new BadRequestException("Cấu hình [" + key + "] chỉ chấp nhận giá trị true hoặc false");
                }
                return trimmedNew.toLowerCase();
            }
            if (isNumeric(trimmedOld) && !isNumeric(trimmedNew)) {
                throw new BadRequestException("Cấu hình [" + key + "] phải là giá trị số hợp lệ");
            }
        }
        return trimmedNew;
    }

    private boolean isNumeric(String val) {
        try {
            new java.math.BigDecimal(val);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /**
     * Ghi nhận Audit Log độc lập mỗi khi có thay đổi tham số cấu hình.
     */
    private void recordConfigAuditLog(UUID adminUserId, UUID configId, String key,
                                      String oldValue, String oldDesc,
                                      String newValue, String newDesc) {
        try {
            Map<String, Object> oldMap = new LinkedHashMap<>();
            oldMap.put("key", key);
            oldMap.put("value", oldValue);
            if (oldDesc != null) {
                oldMap.put("description", oldDesc);
            }

            Map<String, Object> newMap = new LinkedHashMap<>();
            newMap.put("key", key);
            newMap.put("value", newValue);
            if (newDesc != null) {
                newMap.put("description", newDesc);
            }

            AuditLog logEntry = AuditLog.builder()
                    .userId(adminUserId)
                    .action("UPDATE_SYSTEM_CONFIG")
                    .entityType("SYSTEM_CONFIG")
                    .entityId(configId)
                    .oldValues(objectMapper.writeValueAsString(oldMap))
                    .newValues(objectMapper.writeValueAsString(newMap))
                    .build();

            auditLogService.logAction(logEntry);
        } catch (Exception e) {
            log.error("Không thể chuẩn bị AuditLog khi cập nhật cấu hình [key={}]: {}", key, e.getMessage(), e);
        }
    }
}

