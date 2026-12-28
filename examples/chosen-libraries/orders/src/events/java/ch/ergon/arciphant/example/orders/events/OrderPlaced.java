package ch.ergon.arciphant.example.orders.events;

import ch.ergon.arciphant.example.messaging.events.Event;

public record OrderPlaced(String orderId) implements Event {

    @Override
    public String topic() {
        return "orders";
    }
}
