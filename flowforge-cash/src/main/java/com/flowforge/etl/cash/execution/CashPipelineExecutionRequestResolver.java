package com.flowforge.etl.cash.execution;

import com.flowforge.etl.core.domain.PipelineDefinition;
import com.flowforge.etl.core.execution.PipelineExecutor;
import com.flowforge.etl.application.processing.NonRetryablePipelineExecutionRequestException;
import com.flowforge.etl.application.processing.PipelineExecutionRequestPipeline;
import com.flowforge.etl.application.processing.PipelineExecutionRequestPipelineResolver;
import com.flowforge.etl.application.request.PipelineExecutionRequest;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Set;

/**
 * Resolves asynchronous Cash requests into the existing Cash ETL pipeline.
 *
 * <p>The supplied executor must use the same durable execution repository as
 * the lease-protected request handler.</p>
 *
 * <p>A request message carries file system paths. Whoever can write a message (the API,
 * or anyone with access to the outbox table or the queue) must not be able to make the
 * worker read or write anywhere it likes, so a resolver built with allowed roots rejects an
 * input outside the upload root and an output directory outside the output root.</p>
 *
 * <p>The resolver also fingerprints the input with SHA-256. The persist step records that
 * hash in load control, so an identical file is detected as a duplicate whatever its name.</p>
 */
public final class CashPipelineExecutionRequestResolver
        implements PipelineExecutionRequestPipelineResolver {

    public static final String PIPELINE_TYPE = "cash";
    public static final String PIPELINE_ID = "cash-etl";

    private static final String DEFAULT_COLUMNS = "accountCode,currency,amount";
    static final Set<String> ALLOWED_PARAMETERS =
            Set.of("input", "backOfficeCode", "outputDirectory", "columns", "sourceFile",
                    "sourceCode", "delimiter", "hasHeader");

    private final PipelineExecutor executor;
    private final Path allowedInputRoot;
    private final Path allowedOutputRoot;

    /** A resolver that accepts any path; for tests and trusted in-process callers only. */
    public CashPipelineExecutionRequestResolver(PipelineExecutor executor) {
        this(executor, null, null, false);
    }

    /**
     * A resolver that only accepts an input file under {@code allowedInputRoot} and an
     * output directory under {@code allowedOutputRoot}. Symbolic links are resolved before
     * the input is checked, so a link inside the root cannot point outside it.
     */
    public CashPipelineExecutionRequestResolver(
            PipelineExecutor executor, Path allowedInputRoot, Path allowedOutputRoot) {
        this(executor, allowedInputRoot, allowedOutputRoot, true);
    }

    private CashPipelineExecutionRequestResolver(
            PipelineExecutor executor, Path allowedInputRoot, Path allowedOutputRoot,
            boolean restricted) {
        if (executor == null) {
            throw new IllegalArgumentException("Pipeline executor must not be null");
        }
        if (restricted && (allowedInputRoot == null || allowedOutputRoot == null)) {
            throw new IllegalArgumentException("Allowed input and output roots must not be null");
        }
        this.executor = executor;
        this.allowedInputRoot = restricted ? allowedInputRoot.toAbsolutePath().normalize() : null;
        this.allowedOutputRoot = restricted ? allowedOutputRoot.toAbsolutePath().normalize() : null;
    }

    @Override
    public PipelineExecutionRequestPipeline resolve(PipelineExecutionRequest request) {
        if (request == null) {
            throw new NonRetryablePipelineExecutionRequestException(
                    "Pipeline execution request must not be null");
        }
        if (!PIPELINE_TYPE.equals(request.pipelineType())) {
            throw new NonRetryablePipelineExecutionRequestException(
                    "Unsupported pipeline type: " + request.pipelineType());
        }

        Set<String> unknownParameters = request.parameters().keySet().stream()
                .filter(key -> !ALLOWED_PARAMETERS.contains(key))
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
        if (!unknownParameters.isEmpty()) {
            throw new NonRetryablePipelineExecutionRequestException(
                    "Unsupported Cash request parameters: " + unknownParameters);
        }

        Path input = requiredPath(request, "input");
        Path outputDirectory = requiredPath(request, "outputDirectory");
        String backOfficeCode = requiredText(request, "backOfficeCode");
        String columns = request.parameters().getOrDefault("columns", DEFAULT_COLUMNS);
        String sourceFile = request.parameters().getOrDefault(
                "sourceFile", input.getFileName().toString());
        String sourceCode = request.parameters().getOrDefault("sourceCode", backOfficeCode);
        String delimiter = request.parameters().getOrDefault("delimiter", ",");
        String hasHeaderValue = request.parameters().getOrDefault("hasHeader", "true");

        if (allowedInputRoot != null && !input.startsWith(allowedInputRoot)) {
            throw new NonRetryablePipelineExecutionRequestException(
                    "Cash input file is outside the allowed upload directory");
        }
        if (allowedOutputRoot != null && !outputDirectory.startsWith(allowedOutputRoot)) {
            throw new NonRetryablePipelineExecutionRequestException(
                    "Cash output directory is outside the allowed output directory");
        }
        if (!Files.isRegularFile(input) || !Files.isReadable(input)) {
            throw new NonRetryablePipelineExecutionRequestException(
                    "Cash input file does not exist or is not readable: " + input);
        }
        if (allowedInputRoot != null) {
            requireRealPathWithin(input, allowedInputRoot, "Cash input file");
        }
        if (allowedOutputRoot != null && Files.exists(outputDirectory)) {
            requireRealPathWithin(outputDirectory, allowedOutputRoot, "Cash output directory");
        }
        if (!backOfficeCode.matches("[A-Za-z0-9_-]+")) {
            throw new NonRetryablePipelineExecutionRequestException(
                    "backOfficeCode may contain only letters, digits, '_' and '-'.");
        }
        if (columns == null || columns.isBlank()) {
            throw new NonRetryablePipelineExecutionRequestException(
                    "Cash output columns must not be blank");
        }
        if (!sourceCode.matches("[A-Za-z0-9_-]{2,30}")) {
            throw new NonRetryablePipelineExecutionRequestException(
                    "sourceCode may contain only 2-30 letters, digits, '_' and '-'.");
        }
        if (delimiter == null || delimiter.length() != 1) {
            throw new NonRetryablePipelineExecutionRequestException(
                    "CSV delimiter must be one character.");
        }
        if (!"true".equalsIgnoreCase(hasHeaderValue)
                && !"false".equalsIgnoreCase(hasHeaderValue)) {
            throw new NonRetryablePipelineExecutionRequestException(
                    "hasHeader must be true or false.");
        }
        if (sourceFile == null || sourceFile.isBlank() || sourceFile.length() > 260) {
            throw new NonRetryablePipelineExecutionRequestException(
                    "sourceFile must contain 1 to 260 characters.");
        }

        String contentSha256;
        try {
            contentSha256 = CashInputFingerprint.sha256Hex(input);
        } catch (IOException exception) {
            // The file passed the readability check a moment ago: treat this as transient.
            throw new UncheckedIOException("Could not fingerprint the Cash input file", exception);
        }

        PipelineDefinition definition = CashPipelineDefinitionFactory.create(
                PIPELINE_ID, input, backOfficeCode, outputDirectory, columns, sourceFile,
                delimiter, Boolean.parseBoolean(hasHeaderValue), contentSha256);
        return new PipelineExecutionRequestPipeline(definition, executor);
    }

    private static void requireRealPathWithin(Path path, Path root, String description) {
        try {
            Path realRoot = Files.exists(root) ? root.toRealPath() : root;
            if (!path.toRealPath().startsWith(realRoot)) {
                throw new NonRetryablePipelineExecutionRequestException(
                        description + " resolves outside its allowed directory");
            }
        } catch (IOException exception) {
            throw new NonRetryablePipelineExecutionRequestException(
                    description + " could not be resolved", exception);
        }
    }

    private static Path requiredPath(PipelineExecutionRequest request, String key) {
        String value = requiredText(request, key);
        try {
            return Path.of(value).toAbsolutePath().normalize();
        } catch (InvalidPathException exception) {
            throw new NonRetryablePipelineExecutionRequestException(
                    "Invalid path for Cash parameter '" + key + "'", exception);
        }
    }

    private static String requiredText(PipelineExecutionRequest request, String key) {
        String value = request.parameters().get(key);
        if (value == null || value.isBlank()) {
            throw new NonRetryablePipelineExecutionRequestException(
                    "Missing required Cash request parameter: " + key);
        }
        return value.trim();
    }
}
