package de.starwit.rest.controller;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import de.starwit.persistence.exception.NotificationException;
import de.starwit.service.streamprocessing.StreamRecordingService;
import io.swagger.v3.oas.annotations.Operation;

@RestController
@RequestMapping(path = "${rest.base-path}/recorder")
public class RecordingController {
    static final Logger LOG = LoggerFactory.getLogger(RecordingController.class);

    // Optional: the recording service only exists when spring.data.redis.active=true. Without it, the read endpoints
    // report no recordings and the write endpoints are rejected with a notification instead of a 404.
    @Autowired(required = false)
    private StreamRecordingService streamRecordingService;

    @Operation(summary = "current streams, to be recorded")
    @GetMapping
    public List<String> getCurrentRecorderStreams() {
        if (streamRecordingService == null) {
            return List.of();
        }
        return this.streamRecordingService.getStreamsToRecord();
    }

    @Operation(summary = "get all available streams")
    @GetMapping(path = "/all")
    public List<String> getAllAvailableStreams() {
        if (streamRecordingService == null) {
            return List.of();
        }
        return this.streamRecordingService.getAvailableStreams();
    }

    @Operation(summary = "stop all recordings")
    @PostMapping(path = "/stopall")
    public void stopAllRecordings() throws NotificationException {
        requireRecordingService().stopAllRecordings();
    }

    @Operation(summary = "add a stream to record")
    @PostMapping(path = "/start")
    public void startRecording(String streamName) throws NotificationException {
        requireRecordingService().setRecordingEnabled(streamName, true);
    }

    @Operation(summary = "remove a stream from recording")
    @PostMapping(path = "/stop")
    public void stopRecording(String streamName) throws NotificationException {
        requireRecordingService().setRecordingEnabled(streamName, false);
    }

    private StreamRecordingService requireRecordingService() throws NotificationException {
        if (streamRecordingService == null) {
            throw new NotificationException("error.recording.novalkey",
                    "Recording is not available because no Valkey/Redis connection is configured.");
        }
        return streamRecordingService;
    }
}
