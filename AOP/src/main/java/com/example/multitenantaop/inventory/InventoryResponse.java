package com.example.multitenantaop.inventory;

public record InventoryResponse(Long productId, int available) {
    public static InventoryResponse from(Inventory inventory) {
        return new InventoryResponse(inventory.getProductId(), inventory.getAvailable());
    }
}
