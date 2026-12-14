package de.starwit.persistence.repository;

import java.sql.Array;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import de.starwit.persistence.entity.DetectionEntity;

/**
 * Bulk insert of detections. Inserting the rows one by one through JPA costs a round trip and a commit per row
 * (and IDENTITY ids prevent Hibernate from batching), which cannot keep up with recording many streams.
 * Here a whole batch is passed as one array per column and unnested by PostgreSQL in a single statement.
 */
@Repository
public class DetectionBatchRepository {

    // The id is left out: it is filled from detection_id_seq by the column default
    private static final String INSERT_SQL = """
            INSERT INTO detection (stream_id, object_id, class_id, detection_timestamp, latitude, longitude, x, y)
            SELECT * FROM unnest(?::varchar[], ?::varchar[], ?::int4[], ?::text[]::timestamptz[],
                                 ?::float8[], ?::float8[], ?::float8[], ?::float8[])
            """;

    private final JdbcTemplate jdbcTemplate;

    public DetectionBatchRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Inserts all detections in one statement (and transaction): either all rows are stored or none.
     *
     * @return the number of inserted rows
     */
    public int insertAll(List<DetectionEntity> detections) {
        if (detections.isEmpty()) {
            return 0;
        }
        int n = detections.size();
        String[] streamIds = new String[n];
        String[] objectIds = new String[n];
        Integer[] classIds = new Integer[n];
        // ISO-8601 instants (e.g. 2026-01-01T10:00:00.123Z) are parsed exactly by PostgreSQL
        String[] timestamps = new String[n];
        Double[] latitudes = new Double[n];
        Double[] longitudes = new Double[n];
        Double[] xs = new Double[n];
        Double[] ys = new Double[n];
        for (int i = 0; i < n; i++) {
            DetectionEntity d = detections.get(i);
            streamIds[i] = d.getStreamId();
            objectIds[i] = d.getObjectId();
            classIds[i] = d.getClassId();
            timestamps[i] = d.getDetectionTimestamp().toInstant().toString();
            latitudes[i] = d.getLatitude();
            longitudes[i] = d.getLongitude();
            xs[i] = d.getX();
            ys[i] = d.getY();
        }

        Integer inserted = jdbcTemplate.execute((Connection con) -> {
            try (PreparedStatement ps = con.prepareStatement(INSERT_SQL)) {
                Array[] arrays = {
                        con.createArrayOf("varchar", streamIds),
                        con.createArrayOf("varchar", objectIds),
                        con.createArrayOf("int4", classIds),
                        con.createArrayOf("text", timestamps),
                        con.createArrayOf("float8", latitudes),
                        con.createArrayOf("float8", longitudes),
                        con.createArrayOf("float8", xs),
                        con.createArrayOf("float8", ys) };
                try {
                    for (int i = 0; i < arrays.length; i++) {
                        ps.setArray(i + 1, arrays[i]);
                    }
                    return ps.executeUpdate();
                } finally {
                    for (Array array : arrays) {
                        free(array);
                    }
                }
            }
        });
        return inserted == null ? 0 : inserted;
    }

    private static void free(Array array) {
        try {
            array.free();
        } catch (SQLException e) {
            // nothing to do, the array is released with the statement anyway
        }
    }
}
