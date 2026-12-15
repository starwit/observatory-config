-- One row per tracked object: the time span in which it was detected. Derived from the detection table by
-- DetectionObjectSummaryRefreshService and used to compute the object-count histogram cheaply.
-- Only the primary key is indexed so that updates of first_seen/last_seen remain HOT updates.
CREATE TABLE "detection_object_summary" (
    "stream_id"  VARCHAR(255)             NOT NULL,
    "object_id"  VARCHAR(255)             NOT NULL,
    "class_id"   INTEGER                  NOT NULL,
    "first_seen" TIMESTAMP WITH TIME ZONE NOT NULL,
    "last_seen"  TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT "detection_object_summary_pkey" PRIMARY KEY ("stream_id", "object_id")
) WITH (fillfactor = 80);
