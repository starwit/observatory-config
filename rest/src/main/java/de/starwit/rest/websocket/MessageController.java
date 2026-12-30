package de.starwit.rest.websocket;

import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import de.starwit.service.dto.LiveDataStatusDto;
import de.starwit.service.streamprocessing.SaeMessageService;
import io.swagger.v3.oas.annotations.Operation;

@RestController
@RequestMapping(path = "${rest.base-path}/message")
public class MessageController {

    private Logger log = LoggerFactory.getLogger(MessageController.class);

    @Autowired
    SaeMessageService saeMessageService;

    @Operation(summary = "get list of all available message streams")
    @GetMapping(value = "/streams")
    public List<String> getMessageStreams() {
        return saeMessageService.getAvailableStreams();
    }

    @Operation(summary = "get time of the last message (epoch milliseconds) by stream key")
    @GetMapping(value = "/last-timestamps")
    public Map<String, Long> getLastMessageTimestamps() {
        return saeMessageService.getLastMessageTimestamps();
    }

    @Operation(summary = "get availability of live data (Redis/Valkey connection and active streams)")
    @GetMapping(value = "/status")
    public LiveDataStatusDto getLiveDataStatus() {
        return saeMessageService.getLiveDataStatus();
    }
}
