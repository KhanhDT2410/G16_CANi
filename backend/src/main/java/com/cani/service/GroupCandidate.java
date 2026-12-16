package com.cani.service;

import com.cani.entity.Worker;
import com.cani.entity.WorkerGroup;
import java.util.List;
import java.util.Map;
import java.util.UUID;

record GroupCandidate(
        WorkerGroup group,
        Worker leader,
        List<Worker> eligible,
        Map<UUID, WorkerShiftEligibilityService.GroupMemberEvaluationResult> evaluationsByWorkerId,
        double score,
        double medianDist,
        double p90Dist,
        double maxDist,
        int minPackSize,
        int maxClaimableSlots,
        double warningRatio,
        double ghostPenalty
) {
}
