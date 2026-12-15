package de.starwit.persistence.repository;

import java.time.OffsetDateTime;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Maintains the {@code detection_object_summary} table: one row per tracked object holding the time span in
 * which it was detected. The table is derived from {@code detection} and serves the object-count histogram, which
 * would otherwise have to aggregate every detection row of a stream.
 */
@Repository
public class DetectionObjectSummaryRepository {

    /*
     * LEAST/GREATEST make the upsert commutative and idempotent, so overlapping refresh windows, retries and
     * concurrent app instances all converge to the same result. The WHERE clause skips no-op updates.
     */
    private static final String REFRESH_SQL = """
            INSERT INTO detection_object_summary (stream_id, object_id, class_id, first_seen, last_seen)
            SELECT stream_id, object_id, min(class_id), min(detection_timestamp), max(detection_timestamp)
            FROM detection
            WHERE stream_id = ? AND detection_timestamp >= ? AND detection_timestamp < ?
            GROUP BY stream_id, object_id
            ON CONFLICT (stream_id, object_id) DO UPDATE SET
                first_seen = LEAST(detection_object_summary.first_seen, EXCLUDED.first_seen),
                last_seen = GREATEST(detection_object_summary.last_seen, EXCLUDED.last_seen)
            WHERE EXCLUDED.first_seen < detection_object_summary.first_seen
                OR EXCLUDED.last_seen > detection_object_summary.last_seen
            """;

    private final JdbcTemplate jdbcTemplate;

    public DetectionObjectSummaryRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Merges the detections of a stream within {@code [from, to)} into the summary.
     *
     * @return the number of inserted or changed summary rows
     */
    public int refresh(String streamId, OffsetDateTime from, OffsetDateTime to) {
        return jdbcTemplate.update(REFRESH_SQL, streamId, from, to);
    }

    /**
     * @return the stream ids of all cameras, i.e. every stream that detections can be recorded for
     */
    public List<String> findStreamIds() {
        return jdbcTemplate.queryForList("SELECT DISTINCT saestreamkey FROM camera", String.class);
    }

    /**
     * Deletes all objects that were last seen before {@code cutoff}.
     *
     * @return the number of deleted rows
     */
    public int deleteEndedBefore(OffsetDateTime cutoff) {
        return jdbcTemplate.update("DELETE FROM detection_object_summary WHERE last_seen < ?", cutoff);
    }
}
