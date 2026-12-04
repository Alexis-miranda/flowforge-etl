package com.flowforge.etl.api;

import com.flowforge.etl.application.request.PipelineExecutionRequest;
import com.flowforge.etl.application.submission.SubmitExecution;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Stores an uploaded Cash CSV where the worker can read it and submits its execution.
 * If submission fails the stored file is removed, so no orphan file is left behind.
 */
public class CsvUploadService {

    static final int MAX_UPLOAD_BYTES = 25 * 1024 * 1024;
    static final String CASH_PIPELINE_TYPE = "cash";

    private final SubmitExecution submitExecution;
    private final SourceRegistryService sourceRegistryService;
    private final Path uploadDirectory;
    private final Path outputDirectory;
    private final String defaultBackOfficeCode;

    public CsvUploadService(
            SubmitExecution submitExecution,
            SourceRegistryService sourceRegistryService,
            Path uploadDirectory,
            Path outputDirectory,
            String defaultBackOfficeCode) {
        this.submitExecution = submitExecution;
        this.sourceRegistryService = sourceRegistryService;
        this.uploadDirectory = uploadDirectory.toAbsolutePath().normalize();
        this.outputDirectory = outputDirectory.toAbsolutePath().normalize();
        this.defaultBackOfficeCode = defaultBackOfficeCode;
    }

    public PipelineExecutionRequest upload(String fileName, String requestedSourceCode, InputStream body)
            throws IOException {
        String lowerName = fileName == null ? "" : fileName.toLowerCase(Locale.ROOT);
        if (lowerName.isBlank() || !lowerName.endsWith(".csv")
                || fileName.contains("/") || fileName.contains("\\")
                || fileName.equals(".") || fileName.equals("..")) {
            throw new IllegalArgumentException("Only CSV files with a valid filename are accepted");
        }

        SourceRegistryService.SourceConfiguration source = requestedSourceCode == null
                || requestedSourceCode.isBlank()
                ? null : sourceRegistryService.requireEnabledCashSource(requestedSourceCode);
        if (source != null && !lowerName.endsWith(source.fileExtension().toLowerCase(Locale.ROOT))) {
            throw new IllegalArgumentException("Filename extension does not match the selected source");
        }

        byte[] content = body.readNBytes(MAX_UPLOAD_BYTES + 1);
        if (content.length == 0) {
            throw new IllegalArgumentException("Uploaded CSV must not be empty");
        }
        if (content.length > MAX_UPLOAD_BYTES) {
            throw new ResponseStatusException(HttpStatus.CONTENT_TOO_LARGE,
                    "CSV exceeds the 25 MiB upload limit");
        }

        Files.createDirectories(uploadDirectory);
        Files.createDirectories(outputDirectory);
        Path storedFile = uploadDirectory.resolve(UUID.randomUUID() + "-" + fileName).normalize();
        if (!storedFile.startsWith(uploadDirectory)) {
            throw new IllegalArgumentException("Invalid filename");
        }

        Files.write(storedFile, content);
        try {
            return submitExecution.submit(CASH_PIPELINE_TYPE, Map.of(
                    "input", storedFile.toString(),
                    "backOfficeCode", source == null ? defaultBackOfficeCode : source.sourceCode(),
                    "outputDirectory", outputDirectory.toString(),
                    "sourceFile", fileName,
                    "delimiter", source == null ? "," : source.delimiter(),
                    "hasHeader", Boolean.toString(source == null || source.hasHeader()),
                    "sourceCode", source == null ? "LEGACY" : source.sourceCode()));
        } catch (RuntimeException failure) {
            Files.deleteIfExists(storedFile);
            throw failure;
        }
    }
}
