package com.flowforge.etl.api.upload;

import com.flowforge.etl.application.outbox.PipelineExecutionRequestOutbox;
import com.flowforge.etl.application.request.PipelineExecutionRequest;
import com.flowforge.etl.application.submission.SubmitExecution;
import com.flowforge.etl.cash.execution.CashInputFingerprint;
import com.flowforge.etl.cash.execution.CashPipelineDescriptor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import com.flowforge.etl.api.source.SourceRegistryService;

class CsvUploadServiceTest {

    @TempDir
    Path temp;

    private PipelineExecutionRequestOutbox outbox;
    private SourceRegistryService sources;
    private CsvUploadService service;
    private SubmitExecution submit;

    @BeforeEach
    void setUp() {
        outbox = mock(PipelineExecutionRequestOutbox.class);
        sources = mock(SourceRegistryService.class);
        submit = new SubmitExecution(outbox, List.of(CashPipelineDescriptor.DESCRIPTOR),
                Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC));
        service = new CsvUploadService(submit, sources, temp.resolve("uploads"), temp.resolve("output"), "BNYM");
    }

    @Test
    void shouldStoreFileAndEnqueueCashRequestWithLegacyDefaults() throws Exception {
        PipelineExecutionRequest request = service.upload("input.csv", null, csv("a,b\n1,2\n"));

        ArgumentCaptor<PipelineExecutionRequest> queued = ArgumentCaptor.forClass(PipelineExecutionRequest.class);
        verify(outbox).enqueue(queued.capture());
        assertEquals(request, queued.getValue());
        assertEquals("cash", request.pipelineType());
        assertEquals("BNYM", request.parameters().get("backOfficeCode"));
        assertEquals("input." + CashInputFingerprint.sha256Hex("a,b\n1,2\n".getBytes(StandardCharsets.UTF_8))
                .substring(0, 8) + ".csv", request.parameters().get("sourceFile"));
        assertEquals("LEGACY", request.parameters().get("sourceCode"));
        Path stored = Path.of(request.parameters().get("input"));
        assertTrue(stored.startsWith(temp.resolve("uploads")));
        assertEquals("a,b\n1,2\n", Files.readString(stored));
    }

    @Test
    void shouldGiveDifferentFilesWithTheSameNameDifferentIdentifiers() throws Exception {
        String first = service.upload("cash.csv", null, csv("a\n1\n")).parameters().get("sourceFile");
        String second = service.upload("cash.csv", null, csv("a\n2\n")).parameters().get("sourceFile");

        assertTrue(first.startsWith("cash.") && first.endsWith(".csv"), first);
        assertTrue(!first.equals(second), "same name, different content must not collide");
    }

    @Test
    void shouldRefuseContentThatWasAlreadyLoadedUnderAnyName() throws IOException {
        String hash = CashInputFingerprint.sha256Hex("a\n1\n".getBytes(StandardCharsets.UTF_8));
        CsvUploadService withLookup = new CsvUploadService(submit, sources,
                sha -> sha.equals(hash) ? Optional.of("old-name.12345678.csv") : Optional.empty(),
                temp.resolve("uploads"), temp.resolve("output"), "BNYM", 1024);

        ResponseStatusException conflict = assertThrows(ResponseStatusException.class,
                () -> withLookup.upload("renamed.csv", null, csv("a\n1\n")));

        assertEquals(409, conflict.getStatusCode().value());
        verifyNoInteractions(outbox);
        assertTrue(!Files.exists(temp.resolve("uploads")) || isEmpty(temp.resolve("uploads")),
                "a refused duplicate must not leave a stored file");
    }

    @Test
    void shouldApplyTheConfiguredUploadLimit() {
        CsvUploadService small = new CsvUploadService(submit, sources, LoadedFileLookup.NONE,
                temp.resolve("uploads"), temp.resolve("output"), "BNYM", 4);

        ResponseStatusException tooLarge = assertThrows(ResponseStatusException.class,
                () -> small.upload("input.csv", null, csv("12345")));

        assertEquals(413, tooLarge.getStatusCode().value());
        verifyNoInteractions(outbox);
    }

    @Test
    void shouldKeepTheIdentifierWithinTheLoadControlLimit() {
        String id = CsvUploadService.sourceFileIdentifier("x".repeat(300) + ".csv", "a".repeat(64));

        assertEquals(260, id.length());
        assertTrue(id.endsWith(".aaaaaaaa.csv"));
    }

    private static boolean isEmpty(Path directory) throws IOException {
        try (var files = Files.list(directory)) {
            return files.findAny().isEmpty();
        }
    }

    @Test
    void shouldRejectNonCsvAndPathLikeNames() {
        for (String name : List.of("input.txt", "../input.csv", "dir/input.csv", "dir\\input.csv", "")) {
            assertThrows(IllegalArgumentException.class, () -> service.upload(name, null, csv("a\n")), name);
        }
        verifyNoInteractions(outbox);
    }

    @Test
    void shouldRejectEmptyFile() {
        assertThrows(IllegalArgumentException.class, () -> service.upload("input.csv", null, csv("")));
        verify(outbox, never()).enqueue(any());
    }

    @Test
    void shouldRejectFileOverTheLimitWith413() {
        InputStream oversized = new ByteArrayInputStream(new byte[CsvUploadService.MAX_UPLOAD_BYTES + 1]);

        ResponseStatusException tooLarge = assertThrows(ResponseStatusException.class,
                () -> service.upload("input.csv", null, oversized));
        assertEquals(413, tooLarge.getStatusCode().value());
        verify(outbox, never()).enqueue(any());
    }

    @Test
    void shouldDeleteStoredFileWhenTheRequestCannotBeQueued() throws Exception {
        doThrow(new IllegalStateException("database down")).when(outbox).enqueue(any());

        assertThrows(IllegalStateException.class, () -> service.upload("input.csv", null, csv("a\n")));

        try (var files = Files.list(temp.resolve("uploads"))) {
            assertEquals(0, files.count(), "an upload that was not queued must not leave a file behind");
        }
    }

    private static InputStream csv(String content) {
        return new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8));
    }
}
