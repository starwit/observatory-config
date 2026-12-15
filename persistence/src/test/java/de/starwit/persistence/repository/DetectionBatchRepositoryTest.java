package de.starwit.persistence.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

import de.starwit.persistence.TestcontainersConfiguration;
import de.starwit.persistence.entity.DetectionEntity;

/**
 * Tests for DetectionBatchRepository
 */
@DataJpaTest
@Import({ TestcontainersConfiguration.class, DetectionBatchRepository.class })
public class DetectionBatchRepositoryTest {

    private static final String STREAM = "stream-1";

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private DetectionBatchRepository batchRepository;

    @Autowired
    private DetectionRepository detectionRepository;

    @BeforeEach
    public void createPartitions() {
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS detection_test_partition_1 PARTITION OF detection
                FOR VALUES FROM ('2026-01-01 00:00:00+00') TO ('2026-01-01 06:00:00+00')""");
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS detection_test_partition_2 PARTITION OF detection
                FOR VALUES FROM ('2026-01-01 06:00:00+00') TO ('2026-01-01 12:00:00+00')""");
    }

    private static ZonedDateTime at(String time) {
        return ZonedDateTime.parse("2026-01-01T" + time + "Z");
    }

    private static DetectionEntity detection(String objectId, int classId, ZonedDateTime timestamp, Double lat,
            Double lon, Double x, Double y) {
        DetectionEntity d = new DetectionEntity();
        d.setStreamId(STREAM);
        d.setObjectId(objectId);
        d.setClassId(classId);
        d.setDetectionTimestamp(timestamp);
        d.setLatitude(lat);
        d.setLongitude(lon);
        d.setX(x);
        d.setY(y);
        return d;
    }

    private List<DetectionEntity> stored() {
        return detectionRepository.findByStreamIdAndDetectionTimestampBetween(STREAM, at("00:00:00"),
                at("12:00:00"));
    }

    @Test
    public void testInsertsAllColumns() {
        int inserted = batchRepository.insertAll(List.of(
                detection("a1b2", 2, at("05:59:59.123"), 52.4201234567, 10.7801234567, 0.25, 0.75),
                detection("c3d4", 3, at("05:00:00"), null, null, 0.5, 0.5)));

        assertThat(inserted).isEqualTo(2);
        List<DetectionEntity> rows = stored();
        assertThat(rows).hasSize(2);

        DetectionEntity a = rows.stream().filter(d -> d.getObjectId().equals("a1b2")).findFirst().orElseThrow();
        assertThat(a.getId()).isNotNull();
        assertThat(a.getStreamId()).isEqualTo(STREAM);
        assertThat(a.getClassId()).isEqualTo(2);
        assertThat(a.getDetectionTimestamp().toInstant()).isEqualTo(at("05:59:59.123").toInstant());
        assertThat(a.getLatitude()).isEqualTo(52.4201234567);
        assertThat(a.getLongitude()).isEqualTo(10.7801234567);
        assertThat(a.getX()).isEqualTo(0.25);
        assertThat(a.getY()).isEqualTo(0.75);

        DetectionEntity c = rows.stream().filter(d -> d.getObjectId().equals("c3d4")).findFirst().orElseThrow();
        assertThat(c.getLatitude()).isNull();
        assertThat(c.getLongitude()).isNull();
        assertThat(c.getId()).isNotEqualTo(a.getId());
    }

    @Test
    public void testConvertsTimestampsFromOtherZones() {
        ZonedDateTime local = at("10:00:00").withZoneSameInstant(ZoneOffset.ofHours(2));
        batchRepository.insertAll(List.of(detection("a", 1, local, null, null, 0.1, 0.1)));

        assertThat(stored()).singleElement()
                .satisfies(d -> assertThat(d.getDetectionTimestamp().toInstant()).isEqualTo(local.toInstant()));
    }

    @Test
    public void testInsertsLargeBatchSpanningPartitions() {
        List<DetectionEntity> batch = new ArrayList<>();
        for (int i = 0; i < 5000; i++) {
            // 03:00 .. 09:56 - across both partitions
            batch.add(detection("obj" + (i % 50), 2, at("03:00:00").plusSeconds(5L * i), null, null, 0.5, 0.5));
        }

        assertThat(batchRepository.insertAll(batch)).isEqualTo(5000);
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM detection_test_partition_1", Long.class))
                .isEqualTo(2160);
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM detection_test_partition_2", Long.class))
                .isEqualTo(2840);
    }

    @Test
    public void testEmptyBatchIsNoOp() {
        assertThat(batchRepository.insertAll(List.of())).isZero();
        assertThat(stored()).isEmpty();
    }

    @Test
    public void testRowWithoutPartitionFailsWholeBatch() {
        List<DetectionEntity> batch = List.of(
                detection("ok", 1, at("10:00:00"), null, null, 0.1, 0.1),
                detection("no-partition", 1, ZonedDateTime.parse("2020-01-01T00:00:00Z"), null, null, 0.1, 0.1));

        // A single statement: nothing of the batch is stored. (The test transaction is aborted afterwards, so the
        // table cannot be queried here.)
        assertThatThrownBy(() -> batchRepository.insertAll(batch)).isInstanceOf(DataAccessException.class);
    }
}
