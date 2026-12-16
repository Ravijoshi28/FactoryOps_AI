package practice.Dto;

public record InventoryAvailabilityResponse(Long inventoryItemId, int requestedQuantity,
                                            int availableQuantity, boolean available) { }
