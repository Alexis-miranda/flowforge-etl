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
 */
class CoreBusinessVocabularyTest {

    private static final Pattern CASH_LITERAL = Pattern.compile("\"[^\"]*cash[^\"]*\"", Pattern.CASE_INSENSITIVE);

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
        assertEquals(Set.of(), offenders,
                "Engine sources must not contain Cash context keys or step ids; move the rule to flowforge-cash.");
    }
}
