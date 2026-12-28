# Order Intake

Order Intake receives requests to create orders and tracks when the service has accepted responsibility for processing them.

## Language

**Order**

The business record created by processing an **Order Submission**. Its order ID identifies it.

**Order Submission**

A request to create one **Order** with a stable, client-supplied order ID.

**Accepted Order Submission**

An **Order Submission** the service has taken responsibility for processing. Acceptance can precede creation of the **Order**.

**Duplicate Order Submission**

An **Order Submission** whose order ID and order details match those of an existing **Order**.

**Order Submission Conflict**

An **Order Submission** that uses the order ID of an existing **Order** with different order details.

**Order Submission Replay**

An operator-requested reprocessing of an eligible failed **Accepted Order Submission**. It retains the original order ID and order details.
