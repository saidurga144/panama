package com.panamatrix.risk;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class RiskReportWriterTest {
    @TempDir Path directory;
    @Test void writesComputedReportsWithAssumptionsAndBothConfidenceLevels() throws Exception {
        Week5RiskDemo.main(new String[]{directory.toString()});
        var json = new ObjectMapper().readTree(directory.resolve("week5-risk-summary.json").toFile());
        assertEquals("synthetic-demo", json.path("portfolioId").asText());
        assertTrue(json.path("assumptions").size() >= 5);
        assertEquals(20_000, json.path("monteCarloConfiguration").path("scenarios").asInt());
        assertEquals(2, json.path("historical").path("allConfidenceLevels").size());
        assertEquals(8, json.path("stressTests").size());
        assertEquals(5, Files.readAllLines(directory.resolve("var-results.csv")).size());
        assertEquals(9, Files.readAllLines(directory.resolve("week5-stress-test-results.csv")).size());
        assertEquals(Files.readString(directory.resolve("portfolio-risk-report.json")),
                Files.readString(directory.resolve("week5-risk-summary.json")));
    }
}
