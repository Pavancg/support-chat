package com.example.supportchat.assistant.bot;

import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

/**
 * A tool the model may call to look up an order. Sample orders only; a real store would call its order service.
 *
 * Security: the model chooses the order number, but the customer id comes from the application through the
 * tool context, never from the model. A customer can only see their own orders, even if they (or a prompt
 * injection) ask about someone else's order number.
 */
@Component
public class OrderStatusTool {

    /** Key under which the application passes the customer id to the tool. */
    public static final String CUSTOMER_ID = "customerId";

    private static final Logger log = LoggerFactory.getLogger(OrderStatusTool.class);

    record Order(String customerId, String status, String details) {
    }

    /** Sample data: try these with customerId cust-1 or cust-2. */
    static final Map<String, Order> ORDERS = Map.of(
            "1001", new Order("cust-1", "SHIPPED",
                    "2 items, shipped by standard delivery, tracking number TRK-48213, expected in 2 business days"),
            "1002", new Order("cust-1", "PROCESSING", "1 item, being packed, ships today"),
            "1003", new Order("cust-1", "DELIVERED", "3 items, delivered 4 days ago"),
            "2001", new Order("cust-2", "CANCELLED", "cancelled before shipping, refund issued to the original card"));

    @Tool(description = """
            Look up the status of one of the customer's orders by its order number (four digits, for example 1001). \
            Use it whenever the customer asks where an order is or what happened to it. Never guess an order's status.""")
    public String orderStatus(
            @ToolParam(description = "The order number the customer gave, digits only") String orderNumber,
            ToolContext toolContext) {
        String customerId = String.valueOf(toolContext.getContext().get(CUSTOMER_ID));
        String number = orderNumber == null ? "" : orderNumber.replaceAll("\\D", "");
        Order order = ORDERS.get(number);
        log.info("order lookup order={} customer={} found={}", number, customerId,
                order != null && order.customerId().equals(customerId));
        if (order == null || !order.customerId().equals(customerId)) {
            // Same answer for "does not exist" and "belongs to someone else": reveals nothing about other customers.
            return "No order " + number + " was found for this customer. Ask them to check the number.";
        }
        return "Order " + number + ": " + order.status() + ". " + order.details() + ".";
    }
}
