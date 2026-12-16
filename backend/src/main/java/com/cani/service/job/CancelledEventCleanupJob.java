package com.cani.service.job;

import com.cani.entity.Event;
import com.cani.entity.enums.EventStatus;
import com.cani.repository.EventRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * Job định kỳ dọn các sự kiện đã hủy (CANCELLED) quá 7 ngày để tránh phình dữ liệu.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CancelledEventCleanupJob {

    private static final long RETENTION_DAYS = 7L;

    private final EventRepository eventRepository;

    @Scheduled(cron = "${app.jobs.cancelled-event-cleanup-cron:0 0 2 * * *}")
    @Transactional
    public int cleanupExpiredCancelledEvents() {
        Instant cutoff = Instant.now().minus(RETENTION_DAYS, ChronoUnit.DAYS);
        List<Event> events = eventRepository.findAll();
        if (events.isEmpty()) {
            return 0;
        }

        int deletedCount = 0;
        for (Event event : events) {
            if (event == null || event.getStatus() != EventStatus.CANCELLED) {
                continue;
            }
            Instant refTime = event.getUpdatedAt() != null ? event.getUpdatedAt() : event.getCreatedAt();
            if (refTime == null || !refTime.isBefore(cutoff)) {
                continue;
            }
            try {
                eventRepository.delete(event);
                deletedCount++;
            } catch (Exception ex) {
                log.warn("Không thể xóa sự kiện đã hủy {} (có thể đang có dữ liệu ràng buộc đối soát): {}",
                        event.getEventId(), ex.getMessage());
            }
        }

        if (deletedCount > 0) {
            log.info("CancelledEventCleanupJob: Đã xóa {} sự kiện đã hủy quá {} ngày.", deletedCount, RETENTION_DAYS);
        }
        return deletedCount;
    }
}
