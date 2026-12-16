package practice.Dto;

import java.time.LocalDateTime;

public record InventoryItemResponse(Long id, String name, String partNumber, String description,
                                    int availableQuantity, int minimumStockLevel, boolean lowStock,
                                    LocalDateTime createdAt, LocalDateTime updatedAt) { }
