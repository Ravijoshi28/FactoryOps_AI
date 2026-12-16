package practice.Dto;

public record WorkOrderPartResponse(Long inventoryItemId, String name, String partNumber,
                                    int quantityRequired, int availableQuantity, boolean available) { }
