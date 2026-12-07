package com.cani.dto.admin.noshow;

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
public class NoShowCandidateDto {
    private UUID assignmentId;
    private UUID workerId;
    private String workerName;
    private String workerEmail;
    private String workerPhone;
    private UUID shiftId;
    private String shiftCode;
    private String shiftRole;
    private UUID eventId;
    private String eventName;
    private Instant shiftStartTime;
    private Instant shiftEndTime;
    private String assignmentStatus;
}
