package de.starwit.persistence.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import de.starwit.persistence.TestcontainersConfiguration;

/**
 * Tests for DetectionObjectSummaryRepository and the summary-based histogram query of DetectionRepository
 */
@DataJpaTest
@Import({ TestcontainersConfiguration.class, DetectionObjectSummaryRepository.class })
public class DetectionObjectSummaryRepositoryTest {

    private static final String STREAM = "stream-1";
    private static final String OTHER_STREAM = "stream-2";

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private DetectionObjectSummaryRepository summaryRepository;

    @Autowired
    private DetectionRepository detectionRepository;

    @BeforeEach
    public void createPartition() {
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS detection_test_partition PARTITION OF detection
                FOR VALUES FROM ('2026-01-01 00:00:00+00') TO ('2026-01-02 00:00:00+00')""");
    }

    private static OffsetDateTime at(String time) {
        return OffsetDateTime.parse("2026-01-01T" + time + "Z");
    }

    private void insertDetection(String streamId, String objectId, int classId, String time) {
        jdbcTemplate.update("""
                INSERT INTO detection (stream_id, object_id, class_id, detection_timestamp, x, y)
                VALUES (?, ?, ?, ?, 0.5, 0.5)""", streamId, objectId, classId, at(time));
    }

    private void insertSummary(String streamId, String objectId, String firstSeen, String lastSeen) {
        jdbcTemplate.update("""
                INSERT INTO detection_object_summary (stream_id, object_id, class_id, first_seen, last_seen)
                VALUES (?, ?, 1, ?, ?)""", streamId, objectId, at(firstSeen), at(lastSeen));
    }

    private Map<String, Object> summaryOf(String streamId, String objectId) {
        return jdbcTemplate.queryForMap(
                "SELECT class_id, first_seen, last_seen FROM detection_object_summary WHERE stream_id = ? AND object_id = ?",
                streamId, objectId);
    }

    private static OffsetDateTime timestamp(Object value) {
        return ((java.sql.Timestamp) value).toInstant().atOffset(java.time.ZoneOffset.UTC);
    }

    @Test
    public void testRefreshSummarizesDetectionsOfTheStreamWithinTheWindow() {
        insertDetection(STREAM, "a", 2, "10:00:00");
        insertDetection(STREAM, "a", 2, "10:00:30");
        insertDetection(STREAM, "a", 2, "10:01:00");
        insertDetection(STREAM, "b", 3, "10:00:10");
        // Outside of the refreshed window or stream
        insertDetection(STREAM, "c", 1, "11:00:00");
        insertDetection(OTHER_STREAM, "d", 1, "10:00:00");

        summaryRepository.refresh(STREAM, at("09:00:00"), at("10:30:00"));

        assertThat(jdbcTemplate.queryForList("SELECT object_id FROM detection_object_summary ORDER BY object_id",
                String.class)).containsExactly("a", "b");
        Map<String, Object> a = summaryOf(STREAM, "a");
        assertThat(a.get("class_id")).isEqualTo(2);
        assertThat(timestamp(a.get("first_seen"))).isEqualTo(at("10:00:00"));
        assertThat(timestamp(a.get("last_seen"))).isEqualTo(at("10:01:00"));
    }

    @Test
    public void testOverlappingRefreshesExtendButNeverShrinkTheTimeSpan() {
        insertDetection(STREAM, "a", 1, "10:00:00");
        insertDetection(STREAM, "a", 1, "10:00:30");
        insertDetection(STREAM, "a", 1, "10:01:00");

        summaryRepository.refresh(STREAM, at("09:59:00"), at("10:00:45"));
        // Overlapping window that no longer contains the first detection
        summaryRepository.refresh(STREAM, at("10:00:15"), at("10:02:00"));
        // Repeating a window changes nothing
        int changed = summaryRepository.refresh(STREAM, at("10:00:15"), at("10:02:00"));

        assertThat(changed).isZero();
        Map<String, Object> a = summaryOf(STREAM, "a");
        assertThat(timestamp(a.get("first_seen"))).isEqualTo(at("10:00:00"));
        assertThat(timestamp(a.get("last_seen"))).isEqualTo(at("10:01:00"));
    }

    @Test
    public void testDeleteEndedBeforeRemovesOnlyObjectsLastSeenBeforeTheCutoff() {
        insertSummary(STREAM, "ended", "09:00:00", "09:59:59");
        insertSummary(STREAM, "spanning", "09:00:00", "10:00:00");
        insertSummary(STREAM, "later", "11:00:00", "11:30:00");

        int deleted = summaryRepository.deleteEndedBefore(at("10:00:00"));

        assertThat(deleted).isEqualTo(1);
        assertThat(jdbcTemplate.queryForList("SELECT object_id FROM detection_object_summary ORDER BY object_id",
                String.class)).containsExactly("later", "spanning");
    }

    @Test
    public void testHistogramCountsObjectsInEveryBucketTheyWereSeenIn() {
        // Buckets of 10 minutes starting at 10:00: [10:00, 10:10), [10:10, 10:20), [10:20, 10:30]
        insertSummary(STREAM, "first-bucket", "10:01:00", "10:02:00");
        insertSummary(STREAM, "first-two-buckets", "10:05:00", "10:15:00");
        insertSummary(STREAM, "all-buckets", "10:00:00", "10:25:00");
        // Clamped to the interval
        insertSummary(STREAM, "started-before", "09:00:00", "10:03:00");
        insertSummary(STREAM, "ends-after", "10:22:00", "11:00:00");
        // Outside of the interval or stream
        insertSummary(STREAM, "before", "09:00:00", "09:59:59");
        insertSummary(STREAM, "after", "10:30:01", "10:40:00");
        insertSummary(OTHER_STREAM, "other", "10:00:00", "10:30:00");

        ZonedDateTime start = at("10:00:00").toZonedDateTime();
        ZonedDateTime end = at("10:30:00").toZonedDateTime();
        List<BucketCountProjection> buckets = detectionRepository.findObjectCountBuckets(STREAM, start, end, 600);

        assertThat(buckets).containsExactly(
                new BucketCountProjection(0L, 4L),
                new BucketCountProjection(1L, 2L),
                new BucketCountProjection(2L, 2L),
                // The interval end itself falls into the bucket after the last one (as before)
                new BucketCountProjection(3L, 1L));
    }
}
