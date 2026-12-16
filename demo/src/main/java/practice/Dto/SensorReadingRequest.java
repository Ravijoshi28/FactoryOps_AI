package practice.Dto;

import java.math.BigDecimal;
import java.time.Instant;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

public record SensorReadingRequest(
        @NotNull @Digits(integer = 10, fraction = 4) BigDecimal temperature,
        @NotNull @DecimalMin("0.0") @Digits(integer = 10, fraction = 4) BigDecimal vibration,
        @NotNull @DecimalMin("0.0") @Digits(integer = 10, fraction = 4) BigDecimal operatingHours,
        @DecimalMin("0.0") @Digits(integer = 10, fraction = 4) BigDecimal noiseLevel,
        Instant recordedAt) { }
