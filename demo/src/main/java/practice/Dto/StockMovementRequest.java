package practice.Dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Max;
import practice.entity.StockMovementType;

public record StockMovementRequest(@NotNull StockMovementType type,
                                   @Positive @Max(1000000000) int quantity,
                                   @NotBlank @Size(max = 500) String reason) { }
