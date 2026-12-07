package com.flowforge.etl.api.upload;

import com.flowforge.etl.application.request.PipelineExecutionRequest;
import com.flowforge.etl.application.submission.SubmitExecution;
import com.flowforge.etl.cash.execution.CashInputFingerprint;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import com.flowforge.etl.api.source.SourceRegistryService;

/**
 * Stores an uploaded Cash CSV where the worker can read it and submits its execution.
 * If submission fails the stored file is removed, so no orphan file is left behind.
 *
 * <p>Duplicates are identified by content, not by file name. The {@code sourceFile}
 * identifier that the pipeline uses as its key is the uploaded name plus the first eight
 * hex digits of the content's SHA-256 ({@code cash.csv} becomes {@code cash.1a2b3c4d.csv}),
 * so two different files that happen to share a name are both accepted, while the same
 * content under any name is refused here and, authoritatively, by load control.</p>
 */
public class CsvUploadService {

    static final int MAX_UPLOAD_BYTES = 25 * 1024 * 1024;
    static final String CASH_PIPELINE_TYPE = "cash";
    private static final int SOURCE_FILE_MAX_LENGTH = 260;
    private static final int HASH_SUFFIX_LENGTH = 8;

    private final SubmitExecution submitExecution;
    private final SourceRegistryService sourceRegistryService;
    private final LoadedFileLookup loadedFiles;
    private final Path uploadDirectory;
    private final Path outputDirectory;
    private final String defaultBackOfficeCode;
    private final int maxUploadBytes;

    public CsvUploadService(
            SubmitExecution submitExecution,
            SourceRegistryService sourceRegistryService,
            Path uploadDirectory,
            Path outputDirectory,
            String defaultBackOfficeCode) {
        this(submitExecution, sourceRegistryService, LoadedFileLookup.NONE,
                uploadDirectory, outputDirectory, defaultBackOfficeCode, MAX_UPLOAD_BYTES);
    }

    public CsvUploadService(
            SubmitExecution submitExecution,
            SourceRegistryService sourceRegistryService,
            LoadedFileLookup loadedFiles,
            Path uploadDirectory,
            Path outputDirectory,
            String defaultBackOfficeCode,
            int maxUploadBytes) {
        if (maxUploadBytes < 1 || maxUploadBytes > MAX_UPLOAD_BYTES) {
            throw new IllegalArgumentException(
                    "Upload limit must be between 1 byte and " + MAX_UPLOAD_BYTES + " bytes");
        }
        this.submitExecution = submitExecution;
        this.sourceRegistryService = sourceRegistryService;
        this.loadedFiles = loadedFiles;
        this.uploadDirectory = uploadDirectory.toAbsolutePath().normalize();
        this.outputDirectory = outputDirectory.toAbsolutePath().normalize();
        this.defaultBackOfficeCode = defaultBackOfficeCode;
        this.maxUploadBytes = maxUploadBytes;
    }

    public int maxUploadBytes() {
        return maxUploadBytes;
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

        byte[] content = body.readNBytes(maxUploadBytes + 1);
        if (content.length == 0) {
            throw new IllegalArgumentException("Uploaded CSV must not be empty");
        }
        if (content.length > maxUploadBytes) {
            throw new ResponseStatusException(HttpStatus.CONTENT_TOO_LARGE,
                    "CSV exceeds the upload limit of " + maxUploadBytes + " bytes");
        }

        String contentSha256 = CashInputFingerprint.sha256Hex(content);
        loadedFiles.findSourceFileByContentSha256(contentSha256).ifPresent(loaded -> {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "A file with identical content has already been loaded as " + loaded);
        });
        String sourceFile = sourceFileIdentifier(fileName, contentSha256);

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
                    "sourceFile", sourceFile,
                    "delimiter", source == null ? "," : source.delimiter(),
                    "hasHeader", Boolean.toString(source == null || source.hasHeader()),
                    "sourceCode", source == null ? "LEGACY" : source.sourceCode()));
        } catch (RuntimeException failure) {
            Files.deleteIfExists(storedFile);
            throw failure;
        }
    }

    /** {@code name.csv} becomes {@code name.<first 8 hex digits of the hash>.csv}. */
    static String sourceFileIdentifier(String fileName, String contentSha256) {
        int extension = fileName.length() - ".csv".length();
        String suffix = "." + contentSha256.substring(0, HASH_SUFFIX_LENGTH) + fileName.substring(extension);
        String stem = fileName.substring(0, extension);
        int maxStem = SOURCE_FILE_MAX_LENGTH - suffix.length();
        return (stem.length() > maxStem ? stem.substring(0, maxStem) : stem) + suffix;
    }
}
