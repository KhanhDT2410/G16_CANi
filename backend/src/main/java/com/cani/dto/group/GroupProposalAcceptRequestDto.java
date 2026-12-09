package com.cani.dto.group;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GroupProposalAcceptRequestDto {

    /**
     * Danh sách workerId thành viên được chọn (Flexible Roster Squad).
     * Để trống hoặc null: tự động chọn Top min(eligibleCount, remainingWorkers) thành viên đủ điều kiện.
     */
    private List<UUID> memberWorkerIds;

    /**
     * Tùy chọn: chỉ định thành viên làm Đầu mối hiện trường (is_group_leader = true)
     * trong trường hợp Trưởng nhóm không trực tiếp tham gia ca.
     */
    private UUID fieldLeaderWorkerId;
}
