package com.cani.dto.event;

import com.cani.entity.enums.AssignmentSource;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ShiftAttendanceDto {

    private UUID assignmentId;
    private UUID workerId;
    private UUID userId;
    private String workerName;
    private String workerPhone;
    private String avatarUrl;
    private Integer workerReliabilityScore;
    private BigDecimal workerRatingAvg;
    private Integer workerAge;
    private Boolean meetsMinimumAge;
    private String workerDob;
    private UUID shiftId;
    private String jobType;
    private String shiftName;
    private UUID performedSkillId;
    private String performedSkillName;
    private UUID confirmedPerformedSkillId;
    private String confirmedPerformedSkillName;
    private Boolean spExperienceAwarded;
    private Instant spExperienceAwardedAt;
    private Boolean spRatingAwarded;
    private String inviteOverrideReason;
    private String assignmentStatus;
    private Instant checkinTime;
    private Instant checkoutTime;
    private Boolean isOnTime;
    private BigDecimal hoursWorked;
    private Boolean eoConfirmed;
    private Instant eoConfirmedAt;
    private Boolean hasReviewedWorker;
    private String checklistProgress;
    private String checklistRawProgress;
    private Boolean isChecklistCompleted;
    private String proofImageUrl;
    private String paymentStatus;
    private String paymentProofUrl;
    private String externalRef;
    private Instant declaredAt;
    private BigDecimal hourlyWage;
    private BigDecimal allowance;
    private BigDecimal emergencyBonus;
    private BigDecimal plannedWage;
    private BigDecimal agreedWage;
    private BigDecimal declaredAmount;
    private String paymentMethod;
    private String workerConfirmStatus;
    private String workerComment;
    private String workerBio;
    private Integer yearsExperience;

    // Thông tin tài khoản ngân hàng thụ hưởng & mã VietQR phục vụ thanh toán trực tiếp (Non-Escrow)
    private String bankCode;
    private String bankAccountNumber;
    private String bankAccountNumberMasked;
    private String bankAccountName;
    private String vietQrUrl;

    // Nguồn fill ca: MATCHING, DIRECT, BULK, GROUP
    private AssignmentSource source;

    // ID & tên nhóm nếu fill qua nhóm (source = GROUP)
    private UUID groupId;
    private String groupName;
    private Boolean isGroupLeader;

    // Trạng thái tranh chấp gần nhất trên ca phân công (BR-51 / UC-86 AF-02)
    private UUID disputeId;
    private String disputeStatus;
    private String disputeOutcome;
    private Boolean hasOpenDispute;

    // Thông tin tin nhắn trực tiếp EO <-> Worker cho bảng danh sách nhân sự ca
    private Integer unreadMessagesCount;
    private String lastMessagePreview;
    private Instant lastMessageAt;
    private UUID directConversationId;
}
