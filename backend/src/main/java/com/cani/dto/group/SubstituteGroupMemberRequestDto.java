package com.cani.dto.group;

import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SubstituteGroupMemberRequestDto {

    @NotNull(message = "Vui lòng chọn thành viên thay thế trong đội")
    private UUID replacementWorkerId;

    /**
     * Tùy chọn: assignmentId của thành viên vừa hủy hoặc No-Show để ghi nhận lịch sử thay thế.
     */
    private UUID replacedAssignmentId;
}
