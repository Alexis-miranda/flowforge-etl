package com.flowforge.etl.architecture;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * ArchUnit sees types and calls, not string constants. The engine is coupled to Cash
 * through context keys such as {@code "cash.validRecords"} and step ids such as
 * {@code "persist-cash"}, so this test scans the engine sources for them.
 *
 * <p>{@link #KNOWN_OFFENDERS} is the frozen list for this check. It may only shrink: a file
 * that drops its Cash literals must be removed from the list, and no file may be added.
 */
class CoreBusinessVocabularyTest {

    private static final Pattern CASH_LITERAL = Pattern.compile("\"[^\"]*cash[^\"]*\"", Pattern.CASE_INSENSITIVE);

    private static final Set<String> KNOWN_OFFENDERS = Set.of(
            "com/flowforge/etl/core/execution/PipelineExecutionResult.java",
            "com/flowforge/etl/core/execution/PipelineExecutor.java");

    @Test
    void engineSourcesContainNoCashStringLiterals() throws IOException {
        Path sources = ProductionClasses.repositoryRoot().resolve("flowforge-core/src/main/java");
        Set<String> offenders = new TreeSet<>();
        try (Stream<Path> files = Files.walk(sources)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                List<String> lines = Files.readAllLines(file);
                boolean hasCashLiteral = lines.stream()
                        .filter(line -> !line.trim().startsWith("*") && !line.trim().startsWith("//"))
                        .anyMatch(line -> CASH_LITERAL.matcher(line).find());
                if (hasCashLiteral) {
                    offenders.add(sources.relativize(file).toString().replace('\\', '/'));
                }
            }
        }
        assertEquals(KNOWN_OFFENDERS, offenders,
                "Engine files with Cash string literals changed. Remove fixed files from KNOWN_OFFENDERS; never add new ones.");
    }
}
