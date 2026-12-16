package practice.Dto;

import java.time.Instant;
import practice.entity.IncidentSeverity;
import practice.entity.IncidentStatus;

public record IncidentSummary(Long id, String title, IncidentSeverity severity,
                              IncidentStatus status, Instant detectedAt) { }
