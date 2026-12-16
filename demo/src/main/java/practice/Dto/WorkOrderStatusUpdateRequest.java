package practice.Dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import practice.entity.WorkOrderStatus;

public record WorkOrderStatusUpdateRequest(@NotNull WorkOrderStatus status,
                                           @Size(max = 500) String cancellationReason) { }
