package de.starwit.persistence.summary;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import de.starwit.persistence.partitioning.PartitionDdlProvisioner;
import de.starwit.persistence.repository.DetectionObjectSummaryRepository;

import jakarta.annotation.PostConstruct;

/**
 * Periodically folds recently stored detections into {@code detection_object_summary}.
 *
 * Every run processes the window {@code [lastTo - overlap, now)} for every known stream. The overlap picks up
 * detections that were stored late (e.g. because the camera clock lags behind). Re-processing detections is
 * harmless because the summary upsert is idempotent.
 */
@Service
public class DetectionObjectSummaryRefreshService {

    private static final Logger log = LoggerFactory.getLogger(DetectionObjectSummaryRefreshService.class);

    @Value("${detection.object-summary.refreshOverlap:60s}")
    private Duration overlap;

    @Value("${detection.object-summary.initialLookback:10m}")
    private Duration initialLookback;

    private final DetectionObjectSummaryRepository summaryRepository;

    private final PartitionDdlProvisioner ddlProvisioner;

    private boolean supported;

    private OffsetDateTime lastTo;

    public DetectionObjectSummaryRefreshService(DetectionObjectSummaryRepository summaryRepository,
            PartitionDdlProvisioner ddlProvisioner) {
        this.summaryRepository = summaryRepository;
        this.ddlProvisioner = ddlProvisioner;
    }

    @PostConstruct
    public void init() {
        // The refresh SQL relies on PostgreSQL's ON CONFLICT and the partitioned detection table
        supported = ddlProvisioner.isPartitioningSupported();
        if (!supported) {
            log.warn("Database is not PostgreSQL - detection object summary refresh is disabled");
        }
        lastTo = OffsetDateTime.now(ZoneOffset.UTC).minus(initialLookback);
    }

    @Scheduled(fixedDelayString = "${detection.object-summary.refreshInterval:30s}")
    public void runRefresh() {
        if (!supported) {
            return;
        }
        refresh(OffsetDateTime.now(ZoneOffset.UTC));
    }

    synchronized void refresh(OffsetDateTime to) {
        OffsetDateTime from = lastTo.minus(overlap);
        long startNanos = System.nanoTime();

        List<String> streamIds;
        try {
            streamIds = summaryRepository.findStreamIds();
        } catch (RuntimeException e) {
            log.error("Could not determine streams for detection object summary refresh", e);
            return;
        }

        boolean failed = false;
        int changedRows = 0;
        for (String streamId : streamIds) {
            try {
                // Each statement runs in its own (auto-commit) transaction to keep row locks short
                changedRows += summaryRepository.refresh(streamId, from, to);
            } catch (RuntimeException e) {
                failed = true;
                log.error("Failed to refresh detection object summary for stream {}", streamId, e);
            }
        }

        // On failure keep the window start, so the next run catches up on the missed detections
        if (!failed) {
            lastTo = to;
        }

        log.debug("Refreshed detection object summary for {} stream(s) in [{}, {}): {} row(s) changed in {} ms",
                streamIds.size(), from, to, changedRows, Duration.ofNanos(System.nanoTime() - startNanos).toMillis());
    }
}
