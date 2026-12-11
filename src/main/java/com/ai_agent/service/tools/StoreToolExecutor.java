package com.ai_agent.service.tools;

import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class StoreToolExecutor {

    public Map<String, Object> readOrder(long orderId) {
        return Map.of(
                "orderId", orderId,
                "customerId", 104,
                "status", "OUT_FOR_DELIVERY",
                "shippingCarrier", "TV",
                "totalAmount", 485.0,
                "currency", "SAR"
        );
    }

    public Map<String, Object> readCustomer(long customerId) {
        return Map.of(
                "customerId", customerId,
                "name", "Muhammad Yasser",
                "email", "muhammad@example.com",
                "city", "Riyadh"
        );
    }
}