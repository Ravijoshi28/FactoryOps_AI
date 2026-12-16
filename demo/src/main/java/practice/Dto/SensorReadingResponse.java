package practice.Dto;

import java.math.BigDecimal;
import java.time.Instant;

public record SensorReadingResponse(Long id, Long machineId, BigDecimal temperature, BigDecimal vibration,
                                    BigDecimal operatingHours, BigDecimal noiseLevel, Instant recordedAt) { }
