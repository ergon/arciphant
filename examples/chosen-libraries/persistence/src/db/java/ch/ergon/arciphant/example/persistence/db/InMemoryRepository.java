package ch.ergon.arciphant.example.persistence.db;

import java.util.ArrayList;
import java.util.List;

public class InMemoryRepository<T> {

    private final List<T> entries = new ArrayList<>();

    public void add(T entry) {
        entries.add(entry);
    }

    public List<T> findAll() {
        return List.copyOf(entries);
    }
}
