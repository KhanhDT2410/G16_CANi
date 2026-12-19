package com.cani.dto.invite;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class InviteResponseDto {

    private UUID inviteId;
    private String code;
    private String shareLink;
    private String qrContent;
    private UUID eventId;
    private String eventName;
    private String eventDescription;
    private String eventImageUrl;
    private UUID shiftId;
    private String jobType;
    private String shiftDescription;
    private String shiftImageUrl;
    private String venueAddress;
    private com.cani.entity.enums.InviteTargetType targetType;
    private UUID groupId;
    private BigDecimal hourlyWage;
    private BigDecimal allowance;
    private Instant arrivalTime;
    private Instant startTime;
    private Instant endTime;
    private String dressCode;
    private String checklist;
    private String customSkillNotes;
    private Integer maxUses;
    private Integer usedCount;
    private Integer remainingSlots;
    private Instant expiresAt;
    private Boolean isActive;
    private Instant createdAt;
}

