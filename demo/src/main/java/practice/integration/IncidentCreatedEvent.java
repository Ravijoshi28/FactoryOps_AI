package practice.integration;

import java.math.BigDecimal;
import java.time.Instant;
import practice.entity.IncidentSeverity;

/** Small, versioned contract consumed by the Python AI service. */
public record IncidentCreatedEvent(int schemaVersion, Long incidentId, Long organizationId,
        Long machineId, IncidentSeverity severity, Instant detectedAt, BigDecimal temperature,
        BigDecimal vibration, BigDecimal operatingHours, BigDecimal noiseLevel) {
    public static IncidentCreatedEvent from(Long organizationId, Long machineId, Long incidentId,
            IncidentSeverity severity, Instant detectedAt, BigDecimal temperature,
            BigDecimal vibration, BigDecimal operatingHours, BigDecimal noiseLevel) {
        return new IncidentCreatedEvent(1, incidentId, organizationId, machineId, severity,
                detectedAt, temperature, vibration, operatingHours, noiseLevel);
    }
}
