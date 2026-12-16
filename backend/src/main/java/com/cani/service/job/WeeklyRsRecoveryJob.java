package com.cani.service.job;

import com.cani.entity.ReliabilityLog;
import com.cani.entity.Worker;
import com.cani.repository.ReliabilityLogRepository;
import com.cani.repository.WorkerRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/**
 * Job định kỳ hàng tuần cộng +10 điểm uy tín (RS) cho tất cả Worker chưa đạt trần 100.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WeeklyRsRecoveryJob {

    private static final int MAX_RELIABILITY_SCORE = 100;
    private static final int WEEKLY_RECOVERY_AMOUNT = 10;

    private final WorkerRepository workerRepository;
    private final ReliabilityLogRepository reliabilityLogRepository;

    @Scheduled(cron = "${app.jobs.weekly-rs-recovery-cron:0 0 0 * * MON}")
    @Transactional
    public int recoverWeeklyReliabilityScores() {
        List<Worker> workers = workerRepository.findAll();
        if (workers.isEmpty()) {
            return 0;
        }

        List<Worker> updatedWorkers = new ArrayList<>();
        List<ReliabilityLog> logs = new ArrayList<>();

        for (Worker worker : workers) {
            if (worker == null) {
                continue;
            }
            int currentScore = worker.getReliabilityScore() != null
                    ? worker.getReliabilityScore()
                    : MAX_RELIABILITY_SCORE;
            if (currentScore >= MAX_RELIABILITY_SCORE) {
                continue;
            }
            int newScore = Math.min(MAX_RELIABILITY_SCORE, currentScore + WEEKLY_RECOVERY_AMOUNT);
            int delta = newScore - currentScore;
            if (delta <= 0) {
                continue;
            }

            worker.setReliabilityScore(newScore);
            updatedWorkers.add(worker);
            logs.add(ReliabilityLog.builder()
                    .worker(worker)
                    .changeAmount(delta)
                    .reason("Hồi điểm uy tín định kỳ hàng tuần (+10 RS, tối đa 100)")
                    .referenceType("WEEKLY_RECOVERY")
                    .scoreBefore(currentScore)
                    .scoreAfter(newScore)
                    .build());
        }

        if (!updatedWorkers.isEmpty()) {
            workerRepository.saveAll(updatedWorkers);
            reliabilityLogRepository.saveAll(logs);
            log.info("WeeklyRsRecoveryJob: Đã cộng điểm RS hàng tuần cho {} Worker.", updatedWorkers.size());
        }
        return updatedWorkers.size();
    }
}
