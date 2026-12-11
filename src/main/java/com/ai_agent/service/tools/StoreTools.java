
package com.ai_agent.service.tools;

import java.util.List;
import java.util.Map;

public final class StoreTools {

    private StoreTools() {}

    public static List<Map<String, Object>> definitions() {

        return List.of(

                Map.of(
                        "type", "function",
                        "function", Map.of(
                                "name", "fetch_order",
                                "description", "Fetch order details and shipping status by order ID.",
                                "parameters", Map.of(
                                        "type", "object",
                                        "properties", Map.of(
                                                "order_id", Map.of(
                                                        "type", "integer",
                                                        "description", "The store order ID"
                                                )
                                        ),
                                        "required", List.of("order_id"),
                                        "additionalProperties", false
                                )
                        )
                ),

                Map.of(
                        "type", "function",
                        "function", Map.of(
                                "name", "fetch_customer",
                                "description", "Fetch customer profile and delivery city by customer ID.",
                                "parameters", Map.of(
                                        "type", "object",
                                        "properties", Map.of(
                                                "customer_id", Map.of(
                                                        "type", "integer",
                                                        "description", "The customer ID"
                                                )
                                        ),
                                        "required", List.of("customer_id"),
                                        "additionalProperties", false
                                )
                        )
                )

        );
    }
}
