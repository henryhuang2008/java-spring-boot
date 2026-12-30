package orderintake.producer;

import orderintake.entity.OrderSubmission;
import orderintake.entity.OrderTopics;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.apache.kafka.common.header.internals.RecordHeaders;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.support.serializer.JsonDeserializer;
import org.springframework.kafka.support.serializer.JsonSerializer;

class OrderSerializationCompatibilityTest {
    private static final String LEGACY_TYPE = "com.example.orderintake.OrderSubmission";
    private static final String TYPE_MAPPING = LEGACY_TYPE + ":orderintake.entity.OrderSubmission";

    @Test
    void keepsLegacyTypeHeaderAndReadsExistingRecords() {
        OrderSubmission submission = new OrderSubmission(
                UUID.randomUUID(), "customer", BigDecimal.ONE, "USD");
        JsonSerializer<OrderSubmission> serializer = new JsonSerializer<>();
        serializer.configure(Map.of(JsonSerializer.TYPE_MAPPINGS, TYPE_MAPPING), false);
        RecordHeaders headers = new RecordHeaders();
        byte[] payload = serializer.serialize(OrderTopics.PRIMARY, headers, submission);

        assertArrayEquals(LEGACY_TYPE.getBytes(StandardCharsets.UTF_8),
                headers.lastHeader("__TypeId__").value());

        JsonDeserializer<OrderSubmission> deserializer = new JsonDeserializer<>();
        Map<String, Object> configuration = new HashMap<>();
        configuration.put(JsonDeserializer.TYPE_MAPPINGS, TYPE_MAPPING);
        configuration.put(JsonDeserializer.TRUSTED_PACKAGES, "orderintake.entity");
        configuration.put(JsonDeserializer.VALUE_DEFAULT_TYPE, OrderSubmission.class.getName());
        deserializer.configure(configuration, false);
        assertEquals(submission, deserializer.deserialize(OrderTopics.PRIMARY, headers, payload));
    }
}
