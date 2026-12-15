package com.cani.service.ekyc;

import com.cani.service.EventOrganizerEkycService;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class EoEkycQueueScheduler {

    private final EventOrganizerEkycService service;

    @Scheduled(scheduler = "eoEkycScheduler", fixedDelay = 2000)
    public void processNextSubmission() {
        service.processNextBackgroundSubmission();
    }
}
