# Use one product record per flash sale

Each flash sale in v1 has its own product record, including its price, stock, and sale window. Listing the same item in a later sale creates a new product record, so the existing one-order-per-buyer-per-product constraint also enforces one order per sale. This keeps v1's data model simple at the cost of repeating product details across sales. A shared catalog would require a separate sale record and an order uniqueness constraint based on that sale.
