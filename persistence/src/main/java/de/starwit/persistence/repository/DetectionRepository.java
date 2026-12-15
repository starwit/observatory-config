package de.starwit.persistence.repository;

import java.time.ZonedDateTime;
import java.util.List;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import de.starwit.persistence.entity.DetectionEntity;

public interface DetectionRepository extends CustomRepository<DetectionEntity, Long> {

    List<DetectionEntity> findByStreamIdAndDetectionTimestampBetween(String streamId, ZonedDateTime start, ZonedDateTime end);

    @Query("""
            SELECT new de.starwit.persistence.repository.TimestampBounds(
                MIN(d.detectionTimestamp), MAX(d.detectionTimestamp))
            FROM DetectionEntity d WHERE d.streamId = :streamId""")
    TimestampBounds findTimestampBoundsByStreamId(@Param("streamId") String streamId);

    /**
     * Counts the objects per bucket of width {@code bucketSeconds}, starting at {@code start}. Reads the
     * detection_object_summary table (see {@link DetectionObjectSummaryRepository}) instead of the detections:
     * an object counts in every bucket between its first and its last detection. This is approximate (gaps in
     * a track are not visible), which is fine for visualization, but independent of the amount of detections.
     */
    @Query(value = """
            SELECT bucket_index AS bucketIndex, count(*) AS objectCount
            FROM detection_object_summary o
            CROSS JOIN LATERAL generate_series(
                cast(floor(extract(epoch from (greatest(o.first_seen, :start) - :start)) / :bucketSeconds) as bigint),
                cast(floor(extract(epoch from (least(o.last_seen, :end) - :start)) / :bucketSeconds) as bigint)
            ) AS bucket_index
            WHERE o.stream_id = :streamId AND o.last_seen >= :start AND o.first_seen <= :end
            GROUP BY bucket_index ORDER BY bucket_index""", nativeQuery = true)
    List<BucketCountProjection> findObjectCountBuckets(@Param("streamId") String streamId,
            @Param("start") ZonedDateTime start, @Param("end") ZonedDateTime end,
            @Param("bucketSeconds") long bucketSeconds);
}
