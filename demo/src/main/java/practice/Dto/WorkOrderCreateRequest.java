package practice.Dto;

import java.time.Instant;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import practice.entity.WorkOrderPriority;

public record WorkOrderCreateRequest(@NotNull Long incidentId,
                                     @NotBlank @Size(max = 2000) String description,
                                     @NotNull WorkOrderPriority priority,
                                     Instant scheduledAt,
                                     @NotNull @Size(max = 100) List<@NotNull @Valid WorkOrderPartRequest> requiredParts) { }
