package de.starwit.service.streamprocessing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.connection.DataType;
import org.springframework.data.redis.connection.stream.StreamInfo.XInfoStream;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.StreamOperations;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
public class StreamAvailabilityServiceTest {

    private static final long NOW = 1767261600000L;

    @Mock
    private RedisTemplate<String, String> redisTemplate;

    @Mock
    private StreamOperations<String, Object, Object> streamOperations;

    @InjectMocks
    private StreamAvailabilityService service;

    @BeforeEach
    public void setup() {
        ReflectionTestUtils.setField(service, "maxAge", Duration.ofSeconds(1));
        doReturn(streamOperations).when(redisTemplate).opsForStream();
        when(redisTemplate.execute(any(RedisCallback.class))).thenReturn(NOW);
    }

    @Test
    public void testLastMessageTimestampsContainActiveAndInactiveStreams() {
        when(redisTemplate.keys("*")).thenReturn(Set.of("active", "inactive", "empty"));
        mockStream("active", (NOW - 500) + "-3");
        mockStream("inactive", (NOW - 60000) + "-0");
        mockStream("empty", "0-0");

        service.refreshAvailableStreams();

        assertThat(service.isConnected()).isTrue();
        assertThat(service.getAvailableStreams()).containsExactly("active");
        assertThat(service.getLastMessageTimestamps())
                .containsOnlyKeys("active", "inactive")
                .containsEntry("active", NOW - 500)
                .containsEntry("inactive", NOW - 60000);
    }

    @Test
    public void testLastMessageTimestampsAreKeptOnConnectionLoss() {
        when(redisTemplate.keys("*"))
                .thenReturn(Set.of("cam1"))
                .thenThrow(new RedisConnectionFailureException("down"));
        mockStream("cam1", NOW + "-0");

        service.refreshAvailableStreams();
        service.refreshAvailableStreams();

        assertThat(service.isConnected()).isFalse();
        assertThat(service.getAvailableStreams()).isEmpty();
        assertThat(service.getLastMessageTimestamps()).containsEntry("cam1", NOW);
    }

    private void mockStream(String key, String lastGeneratedId) {
        XInfoStream info = mock(XInfoStream.class);
        when(info.lastGeneratedId()).thenReturn(lastGeneratedId);
        when(redisTemplate.type(key)).thenReturn(DataType.STREAM);
        when(streamOperations.info(key)).thenReturn(info);
    }
}
