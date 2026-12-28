package ch.ergon.arciphant.example.orders.events;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class OrderPlacedTest {

    @Test
    void isPublishedToOrdersTopic() {
        assertEquals("orders", new OrderPlaced("order-1").topic());
    }
}
