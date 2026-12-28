package ch.ergon.arciphant.example.orders.domain;

import ch.ergon.arciphant.example.orders.api.OrderId;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class OrderTest {

    @Test
    void orderHasCustomer() {
        assertEquals("Example Customer", new Order(new OrderId("order-1"), "Example Customer").customer());
    }
}
