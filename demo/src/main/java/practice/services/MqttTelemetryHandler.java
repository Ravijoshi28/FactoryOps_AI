package practice.services;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import practice.Dto.SensorReadingRequest;

@Component
public class MqttTelemetryHandler {
    private static final Logger log = LoggerFactory.getLogger(MqttTelemetryHandler.class);
    private static final Pattern TOPIC = Pattern.compile("^factory/(\\d+)/machine/(\\d+)/telemetry$");
    private final JsonMapper mapper;
    private final SensorReadingService readings;

    public MqttTelemetryHandler(JsonMapper mapper, SensorReadingService readings) {
        this.mapper = mapper;
        this.readings = readings;
    }

    public void handle(String payload, String topic) {
        try {
            Matcher match = TOPIC.matcher(topic);
            if (!match.matches()) throw new IllegalArgumentException("Invalid telemetry topic");
            if (payload == null || payload.length() > 4096) throw new IllegalArgumentException("Invalid telemetry payload size");
            JsonNode json = mapper.readTree(payload);
            if (!json.isObject() || !json.hasNonNull("deviceKey") || !json.hasNonNull("temperature")
                    || !json.hasNonNull("vibration") || !json.hasNonNull("operatingHours"))
                throw new IllegalArgumentException("Required telemetry fields are missing");
            rejectUnknown(json);
            BigDecimal temperature = decimal(json, "temperature", false);
            BigDecimal vibration = decimal(json, "vibration", true);
            BigDecimal hours = decimal(json, "operatingHours", true);
            BigDecimal noise = json.hasNonNull("noiseLevel") ? decimal(json, "noiseLevel", true) : null;
            Instant recordedAt = json.hasNonNull("recordedAt") ? Instant.parse(json.get("recordedAt").asText()) : Instant.now();
            readings.ingestTelemetry(Long.valueOf(match.group(1)), Long.valueOf(match.group(2)),
                    json.get("deviceKey").asText(), new SensorReadingRequest(temperature, vibration, hours, noise, recordedAt));
        } catch (Exception ex) {
            log.warn("Rejected MQTT telemetry topic={} reason={}", topic, ex.getMessage());
        }
    }

    private BigDecimal decimal(JsonNode node, String field, boolean nonNegative) {
        if (!node.get(field).isNumber()) throw new IllegalArgumentException("Telemetry field must be numeric: " + field);
        BigDecimal value = node.get(field).decimalValue();
        if (value.precision() - value.scale() > 10 || Math.max(value.scale(), 0) > 4
                || (nonNegative && value.signum() < 0)) throw new IllegalArgumentException("Telemetry value out of range: " + field);
        return value;
    }

    private void rejectUnknown(JsonNode node) {
        var allowed = java.util.Set.of("deviceKey", "temperature", "vibration", "operatingHours", "noiseLevel", "recordedAt");
        node.fieldNames().forEachRemaining(field -> { if (!allowed.contains(field)) throw new IllegalArgumentException("Unknown telemetry field: " + field); });
    }
}
