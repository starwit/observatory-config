package de.starwit.persistence.summary;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import de.starwit.persistence.partitioning.PartitionDdlProvisioner;
import de.starwit.persistence.repository.DetectionObjectSummaryRepository;

/**
 * Tests for DetectionObjectSummaryRefreshService
 */
public class DetectionObjectSummaryRefreshServiceTest {

    private static final Duration OVERLAP = Duration.ofSeconds(60);
    private static final OffsetDateTime T0 = OffsetDateTime.parse("2026-01-01T10:00:00Z");

    private DetectionObjectSummaryRepository summaryRepository;
    private PartitionDdlProvisioner ddlProvisioner;
    private DetectionObjectSummaryRefreshService service;

    @BeforeEach
    public void setUp() {
        summaryRepository = mock(DetectionObjectSummaryRepository.class);
        ddlProvisioner = mock(PartitionDdlProvisioner.class);
        when(ddlProvisioner.isPartitioningSupported()).thenReturn(true);
        when(summaryRepository.findStreamIds()).thenReturn(List.of("s1", "s2"));

        service = new DetectionObjectSummaryRefreshService(summaryRepository, ddlProvisioner);
        ReflectionTestUtils.setField(service, "overlap", OVERLAP);
        ReflectionTestUtils.setField(service, "initialLookback", Duration.ofMinutes(10));
        service.init();
        ReflectionTestUtils.setField(service, "lastTo", T0);
    }

    @Test
    public void testConsecutiveRefreshesOverlap() {
        OffsetDateTime t1 = T0.plusSeconds(30);
        OffsetDateTime t2 = t1.plusSeconds(30);

        service.refresh(t1);
        service.refresh(t2);

        verify(summaryRepository).refresh("s1", T0.minus(OVERLAP), t1);
        verify(summaryRepository).refresh("s2", T0.minus(OVERLAP), t1);
        verify(summaryRepository).refresh("s1", t1.minus(OVERLAP), t2);
        verify(summaryRepository).refresh("s2", t1.minus(OVERLAP), t2);
    }

    @Test
    public void testFailedRefreshIsCaughtUpByTheNextRun() {
        OffsetDateTime t1 = T0.plusSeconds(30);
        OffsetDateTime t2 = t1.plusSeconds(30);
        when(summaryRepository.refresh("s2", T0.minus(OVERLAP), t1)).thenThrow(new RuntimeException("db down"));

        service.refresh(t1);
        service.refresh(t2);

        // The window start did not advance, so the second run covers the failed window as well
        verify(summaryRepository).refresh("s1", T0.minus(OVERLAP), t2);
        verify(summaryRepository).refresh("s2", T0.minus(OVERLAP), t2);
    }

    @Test
    public void testUnsupportedDatabaseSkipsRefresh() {
        when(ddlProvisioner.isPartitioningSupported()).thenReturn(false);
        service.init();

        service.runRefresh();

        verify(summaryRepository, never()).findStreamIds();
        verify(summaryRepository, never()).refresh(any(), any(), any());
    }
}
