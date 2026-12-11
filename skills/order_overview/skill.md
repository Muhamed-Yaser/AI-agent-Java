# Order Overview

Use this skill when the user asks about order details, shipping status, or customer information.

## Steps
1. Call `fetch_order` with `order_id` to get order details.
2. If the user asks about the customer or their details, call `fetch_customer` using `customerId` returned by `fetch_order`.
3. Use only data returned from the tools and never guess missing values.