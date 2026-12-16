package practice.Dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Max;

public record InventoryItemCreateRequest(@NotBlank @Size(max = 150) String name,
                                         @NotBlank @Size(max = 80) String partNumber,
                                         @Size(max = 1000) String description,
                                         @Min(0) @Max(1000000000) int initialQuantity,
                                         @Min(0) int minimumStockLevel) { }
