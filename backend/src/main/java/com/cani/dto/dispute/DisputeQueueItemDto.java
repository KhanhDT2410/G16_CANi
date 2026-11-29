package com.cani.dto.dispute;

import com.cani.entity.enums.DisputeStatus;
import com.cani.entity.enums.DisputeType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

/**
 * Hàng đợi tranh chấp cho Customer Care (SRS UC-109, BR-57:
 * thứ tự ưu tiên = (1) đã escalate, (2) rủi ro SLA < 1 ngày, (3) nộp cũ nhất).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DisputeQueueItemDto {

    private UUID id;
    private UUID assignmentId;
    private DisputeType type;
    private String title;
    private DisputeStatus status;
    private Instant slaDeadline;
    private Instant createdAt;
    private Instant resolvedAt;
    private UUID complainantId;
    private String complainantName;
    private String complainantRole;
    private UUID respondentId;
    private String respondentName;
    private String respondentRole;
    private UUID assignedTo;
    private String assignedToName;

    private String eventName;
    private String jobType;
    private Instant shiftStartTime;
    private Instant shiftEndTime;
    private String shiftLocation;

    /**
     * true nếu đơn đã bị escalate lên Admin (ưu tiên cao nhất, BR-57).
     */
    private boolean escalated;

    /**
     * true nếu còn dưới 24h đến hạn SLA (rủi ro, BR-57).
     */
    private boolean slaAtRisk;

    private Integer unreadCount;
    private Integer workerUnreadCount;
    private Integer eoUnreadCount;
    private String workerName;
    private String eoName;
    private String lastMessageSenderParty;
    private String lastMessageSenderName;
    private Instant lastMessageAt;
}
