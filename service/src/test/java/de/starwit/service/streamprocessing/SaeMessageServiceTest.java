package de.starwit.service.streamprocessing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

import java.time.ZonedDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.google.protobuf.ByteString;

import de.starwit.persistence.entity.DetectionEntity;
import de.starwit.persistence.repository.DetectionBatchRepository;
import de.starwit.visionapi.Common.GeoCoordinate;
import de.starwit.visionapi.Sae.BoundingBox;
import de.starwit.visionapi.Sae.Detection;
import de.starwit.visionapi.Sae.SaeMessage;
import de.starwit.visionapi.Sae.VideoFrame;

@ExtendWith(MockitoExtension.class)
public class SaeMessageServiceTest {

    @Mock
    private DetectionBatchRepository batchRepository;

    @InjectMocks
    private SaeMessageService service;

    @Captor
    private ArgumentCaptor<List<DetectionEntity>> captor;

    @Test
    public void testSaveMessageInsertsAllDetectionsOfTheMessageAtOnce() {
        SaeMessage message = SaeMessage.newBuilder()
                .setFrame(VideoFrame.newBuilder().setTimestampUtcMs(1767261600123L))
                .addDetections(Detection.newBuilder()
                        .setObjectId(ByteString.copyFrom(new byte[] { 0x0a, (byte) 0xff }))
                        .setClassId(2)
                        .setBoundingBox(BoundingBox.newBuilder().setMinX(0.1f).setMaxX(0.3f).setMinY(0.5f).setMaxY(0.7f))
                        .setGeoCoordinate(GeoCoordinate.newBuilder().setLatitude(52.42).setLongitude(10.78)))
                .addDetections(Detection.newBuilder()
                        .setObjectId(ByteString.copyFrom(new byte[] { 0x01 }))
                        .setClassId(3)
                        .setBoundingBox(BoundingBox.newBuilder().setMinX(0f).setMaxX(1f).setMinY(0f).setMaxY(1f)))
                .build();

        service.saveMessage(message, "cam1");

        verify(batchRepository).insertAll(captor.capture());
        List<DetectionEntity> detections = captor.getValue();
        assertThat(detections).hasSize(2);

        DetectionEntity first = detections.get(0);
        assertThat(first.getStreamId()).isEqualTo("cam1");
        assertThat(first.getObjectId()).isEqualTo("0aff");
        assertThat(first.getClassId()).isEqualTo(2);
        assertThat(first.getDetectionTimestamp().toInstant())
                .isEqualTo(ZonedDateTime.parse("2026-01-01T10:00:00.123Z").toInstant());
        assertThat(first.getX()).isCloseTo(0.2, org.assertj.core.data.Offset.offset(1e-6));
        assertThat(first.getY()).isCloseTo(0.6, org.assertj.core.data.Offset.offset(1e-6));
        assertThat(first.getLatitude()).isEqualTo(52.42);
        assertThat(first.getLongitude()).isEqualTo(10.78);

        DetectionEntity second = detections.get(1);
        assertThat(second.getObjectId()).isEqualTo("01");
        assertThat(second.getClassId()).isEqualTo(3);
        assertThat(second.getLatitude()).isNull();
        assertThat(second.getLongitude()).isNull();
    }
}
