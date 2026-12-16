package practice.Dto;

import java.time.Instant;
import practice.entity.StockMovementType;

public record InventoryTransactionResponse(Long id, Long inventoryItemId, StockMovementType type,
                                           int quantityDelta, int balanceAfter, String reason,
                                           Long actorUserId, Instant occurredAt) { }
