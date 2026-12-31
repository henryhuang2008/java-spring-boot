package com.example.multitenantaop.inventory;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InventoryRepository extends JpaRepository<Inventory, Long> {
    @Modifying
    @Query("update Inventory i set i.available = i.available - :quantity "
            + "where i.productId = :productId and i.available >= :quantity")
    int reserve(@Param("productId") Long productId, @Param("quantity") int quantity);
}
