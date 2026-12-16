package practice.Dto;

import java.math.BigDecimal;
import java.time.Instant;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import practice.entity.IncidentSeverity;

public record IncidentCreateRequest(
        @NotNull Long machineId,
        @NotBlank @Size(max = 180) String title,
        @NotBlank @Size(max = 2000) String description,
        @NotBlank @Size(max = 2000) String symptoms,
        @NotNull IncidentSeverity severity,
        @DecimalMin("-999999999999.9999") @DecimalMax("999999999999.9999") BigDecimal observedTemperature,
        @DecimalMin("-999999999999.9999") @DecimalMax("999999999999.9999") BigDecimal observedVibration,
        @DecimalMin("0") @DecimalMax("999999999999.9999") BigDecimal observedOperatingHours,
        @DecimalMin("-999999999999.9999") @DecimalMax("999999999999.9999") BigDecimal observedNoiseLevel,
        Instant occurredAt) { }
