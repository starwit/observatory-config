package de.starwit.service.streamprocessing;

import java.time.Duration;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.connection.DataType;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "spring.data.redis.active", havingValue = "true", matchIfMissing = true)
public class StreamAvailabilityService {

    private Logger log = LoggerFactory.getLogger(this.getClass());

    @Value("${spring.data.redis.maxStreamAge:1s}")
    private Duration maxAge;

    @Autowired
    private RedisTemplate<String, String> redisTemplate;

    private Set<String> previouslyActiveStreams = new HashSet<>();

    private final Set<String> availableStreams = ConcurrentHashMap.newKeySet();

    private final Map<String, Long> lastMessageTimestamps = new ConcurrentHashMap<>();

    private volatile boolean connected = false;

    /**
     * @return the SAE streams that have received messages recently, as determined
     *         by the latest monitoring run.
     */
    public List<String> getAvailableStreams() {
        return availableStreams.stream().toList();
    }

    /**
     * Timestamps are kept if a stream disappears or the connection is lost, as they still denote the last message
     * that has been seen since application start.
     *
     * @return the time (epoch milliseconds) at which the last message was added to each known SAE stream, by stream key
     */
    public Map<String, Long> getLastMessageTimestamps() {
        return Map.copyOf(lastMessageTimestamps);
    }

    /**
     * @return whether Redis/Valkey was reachable during the latest monitoring run.
     */
    public boolean isConnected() {
        return connected;
    }

    @Scheduled(fixedRate = 2000)
    public void refreshAvailableStreams() {
        try {
            updateAvailableStreams();
            if (!connected) {
                log.info("Connection to Redis/Valkey is available");
            }
            connected = true;
        } catch (RuntimeException e) {
            if (connected) {
                log.warn("Connection to Redis/Valkey lost, live data is not available: {}", e.getMessage());
            }
            connected = false;
            this.availableStreams.clear();
            this.previouslyActiveStreams = new HashSet<>();
        }
    }

    private void updateAvailableStreams() {
        // Get the set of available streams
        Set<String> allKeys = redisTemplate.keys("*");

        Set<String> streamKeys = allKeys.stream()
                .filter(k -> redisTemplate.type(k) == DataType.STREAM)
                .collect(Collectors.toSet());

        // The age calculation can yield negative results, which is fine in this case
        // but smth to keep in mind
        Long serverTime = getServerTime();
        Set<String> recentlyUpdatedStreams = streamKeys.stream()
                .filter(k -> (serverTime - updateLastMessageTimestamp(k)) < maxAge.toMillis())
                .collect(Collectors.toSet());

        if (!setsEqual(recentlyUpdatedStreams, previouslyActiveStreams)) {
            this.availableStreams.retainAll(recentlyUpdatedStreams);
            this.availableStreams.addAll(recentlyUpdatedStreams);
            this.previouslyActiveStreams = recentlyUpdatedStreams;
            log.info("Available streams changed: " + Arrays.toString(recentlyUpdatedStreams.toArray()));
        }
    }

    private Long getServerTime() {
        return redisTemplate.execute(new RedisCallback<Long>() {
            @Override
            public Long doInRedis(RedisConnection connection) throws DataAccessException {
                return connection.serverCommands().time();
            }
        });
    }

    private long updateLastMessageTimestamp(String streamKey) {
        // Unlike the last entry id, the last generated id is also available if all entries have been trimmed
        String lastMessageId = redisTemplate.opsForStream().info(streamKey).lastGeneratedId();
        long lastMessageTimestamp = Long.parseLong(lastMessageId.split("-")[0]);
        // The id is 0-0 if the stream never contained a message
        if (lastMessageTimestamp > 0) {
            lastMessageTimestamps.put(streamKey, lastMessageTimestamp);
        }
        return lastMessageTimestamp;
    }

    private <T> boolean setsEqual(Set<T> set1, Set<T> set2) {
        Set<T> union = new HashSet<>(set1);
        union.addAll(set2);

        return set1.size() == union.size() && set2.size() == union.size();
    }
}
