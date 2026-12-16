package practice.Dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record WorkOrderPartRequest(@NotNull Long inventoryItemId,
                                   @Min(1) @Max(1000000000) int quantityRequired) { }
