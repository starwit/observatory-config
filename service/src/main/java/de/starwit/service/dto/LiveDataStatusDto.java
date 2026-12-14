package de.starwit.service.dto;

import java.util.List;

/**
 * Availability of live data for the frontend.
 *
 * @param brokerConnected whether the Redis/Valkey instance delivering the SAE streams is reachable
 * @param availableStreams the SAE streams that have received messages recently (empty if the broker is not connected)
 */
public record LiveDataStatusDto(boolean brokerConnected, List<String> availableStreams) {
}
