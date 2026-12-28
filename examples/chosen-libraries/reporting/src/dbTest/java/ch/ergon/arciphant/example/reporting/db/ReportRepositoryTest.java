package ch.ergon.arciphant.example.reporting.db;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ReportRepositoryTest {

    @Test
    void findsAddedReport() {
        var repository = new ReportRepository();
        repository.add("monthly");

        assertEquals(List.of("monthly"), repository.findAll());
    }
}
