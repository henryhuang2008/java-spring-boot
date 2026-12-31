package com.example.multitenantaop.inventory;

import com.example.multitenantaop.api.ResourceNotFoundException;
import com.example.multitenantaop.tenancy.TenantRoute;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InventoryService {
    private final InventoryRepository inventory;

    public InventoryService(InventoryRepository inventory) { this.inventory = inventory; }

    @TenantRoute
    @Transactional(readOnly = true)
    public InventoryResponse get(Long productId) {
        return InventoryResponse.from(inventory.findById(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product inventory was not found")));
    }
}
