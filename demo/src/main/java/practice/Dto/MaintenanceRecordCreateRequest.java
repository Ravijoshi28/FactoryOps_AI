package practice.Dto;

import java.time.Instant;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import practice.entity.MaintenanceType;

public record MaintenanceRecordCreateRequest(@NotNull Long machineId,
                                             Long incidentId,
                                             @NotBlank @Size(max = 2000) String description,
                                             @NotNull MaintenanceType maintenanceType,
                                             Long performedByUserId,
                                             Instant performedAt,
                                             @Size(max = 2000) String remarks) { }
