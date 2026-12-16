package practice.Dto;

import jakarta.validation.constraints.NotNull;

public record WorkOrderAssignmentRequest(@NotNull Long technicianId) { }
