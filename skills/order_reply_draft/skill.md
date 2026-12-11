# Order Reply Draft

Use this skill when the user asks to draft or write a customer support reply regarding an order.

## Steps
1. Call `fetch_order` with `order_id` to inspect the current order status and shipping details.
2. If customer context is needed for a polite or personalized reply, call `fetch_customer` using `customerId`.
3. Write a clear, polite customer support reply based strictly on the tool data.