package practice.Dto;

import jakarta.validation.constraints.NotNull;
import practice.entity.IncidentStatus;

public record IncidentStatusUpdateRequest(@NotNull IncidentStatus status) { }
