package practice.Dto;

import java.time.Instant;
import java.time.LocalDateTime;
import practice.entity.IncidentSeverity;
import practice.entity.IncidentStatus;
import practice.entity.DiagnosisProcessingStatus;

public record IncidentResponse(Long id, Long machineId, String machineName, String machineCode,
                               String title, String description, String symptoms, String reportedByName,
                               boolean manualReport, java.math.BigDecimal observedTemperature,
                               java.math.BigDecimal observedVibration, java.math.BigDecimal observedOperatingHours,
                               java.math.BigDecimal observedNoiseLevel, IncidentSeverity severity,
                               IncidentStatus status, DiagnosisProcessingStatus diagnosisStatus,
                               Instant detectedAt, Instant resolvedAt,
                               LocalDateTime createdAt, LocalDateTime updatedAt) { }
