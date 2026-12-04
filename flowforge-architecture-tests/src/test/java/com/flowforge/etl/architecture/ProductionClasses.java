package com.flowforge.etl.architecture;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Imports the compiled production classes of every module once per test run.
 *
 * <p>Classes are read from each module's {@code target/classes} instead of the jars because
 * Spring Boot repackages the flowforge-api and flowforge-worker jars (classes move under BOOT-INF). Maven runs this
 * module after all of them, so the directories exist; a missing one fails loudly instead of
 * silently checking nothing.
 */
final class ProductionClasses {

    static final List<String> MODULES = List.of(
            "flowforge-core",
            "flowforge-application",
            "flowforge-infra-postgres",
            "flowforge-infra-rabbitmq",
            "flowforge-connectors",
            "flowforge-cash",
            "flowforge-api",
            "flowforge-worker");

    private static JavaClasses classes;

    private ProductionClasses() {
    }

    static synchronized JavaClasses all() {
        if (classes == null) {
            List<Path> paths = MODULES.stream().map(ProductionClasses::classesOf).toList();
            classes = new ClassFileImporter().importPaths(paths);
        }
        return classes;
    }

    static Path repositoryRoot() {
        Path workingDirectory = Path.of("").toAbsolutePath();
        return workingDirectory.getFileName().toString().equals("flowforge-architecture-tests")
                ? workingDirectory.getParent()
                : workingDirectory;
    }

    private static Path classesOf(String module) {
        Path path = repositoryRoot().resolve(module).resolve("target/classes");
        if (!Files.isDirectory(path)) {
            throw new IllegalStateException("Compiled classes not found for " + module + ": " + path
                    + ". Build the whole reactor (mvn verify) before running the architecture tests.");
        }
        return path;
    }
}
