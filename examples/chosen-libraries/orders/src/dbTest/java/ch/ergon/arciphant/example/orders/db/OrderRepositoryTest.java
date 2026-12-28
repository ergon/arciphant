package ch.ergon.arciphant.example.orders.db;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class OrderRepositoryTest {

    @Test
    void findsAddedOrder() {
        var repository = new OrderRepository();
        repository.add("order-1");

        assertEquals(List.of("order-1"), repository.findAll());
    }
}
