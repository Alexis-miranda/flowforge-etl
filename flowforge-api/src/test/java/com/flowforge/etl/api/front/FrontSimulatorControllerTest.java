package com.flowforge.etl.api.front;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import com.flowforge.etl.api.security.SecurityConfiguration;

@WebMvcTest(FrontSimulatorController.class)
@Import(SecurityConfiguration.class)
class FrontSimulatorControllerTest {
    @Autowired MockMvc mvc;
    @MockitoBean FrontSimulatorService simulator;

    @Test
    void viewerCanReadAcknowledgements() throws Exception {
        when(simulator.recent(25)).thenReturn(List.of());
        mvc.perform(get("/api/front/receipts").with(user("viewer").roles("VIEWER")))
                .andExpect(status().isOk());
    }


    @Test
    void viewerCanReadReceiptDetails() throws Exception {
        when(simulator.findReceipt("7b2f6a7c-5b7f-4e3f-a7d1-b2c3d4e5f607")).thenReturn(
                new FrontSimulatorService.Receipt("7b2f6a7c-5b7f-4e3f-a7d1-b2c3d4e5f607",
                        "test.csv", "TEST", "newcash_TEST.csv", "a".repeat(64),
                        "ACCEPTED", 1, 1, 0, null, Instant.EPOCH));
        mvc.perform(get("/api/front/receipts/7b2f6a7c-5b7f-4e3f-a7d1-b2c3d4e5f607")
                .with(user("viewer").roles("VIEWER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sourceFile").value("test.csv"));
    }

    @Test
    void viewerCanDownloadPublishedCsvArtifact() throws Exception {
        when(simulator.download("7b2f6a7c-5b7f-4e3f-a7d1-b2c3d4e5f607"))
                .thenReturn(new FrontSimulatorService.DownloadedArtifact(
                        "newcash_TEST.csv", "accountCode,currency,amount\\n".getBytes(),
                        "a".repeat(64)));
        mvc.perform(get("/api/front/receipts/7b2f6a7c-5b7f-4e3f-a7d1-b2c3d4e5f607/file")
                .with(user("viewer").roles("VIEWER")))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"newcash_TEST.csv\""))
                .andExpect(content().contentType("text/csv"))
                .andExpect(content().string("accountCode,currency,amount\\n"));
    }

    @Test
    void viewerCannotSubmitArtifact() throws Exception {
        mvc.perform(post("/api/front/receipts")
                .with(user("viewer").roles("VIEWER"))
                .contentType("application/json")
                .content("{\"sourceFile\":\"test.csv\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCanSubmitArtifact() throws Exception {
        when(simulator.receive("test.csv")).thenReturn(new FrontSimulatorService.Receipt(
                "7b2f6a7c-5b7f-4e3f-a7d1-b2c3d4e5f607", "test.csv", "TEST",
                "newcash_TEST.csv", "a".repeat(64), "ACCEPTED", 1, 1, 0, null, Instant.EPOCH));
        mvc.perform(post("/api/front/receipts")
                .with(user("admin").roles("ADMIN"))
                .contentType("application/json")
                .content("{\"sourceFile\":\"test.csv\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("ACCEPTED"))
                .andExpect(jsonPath("$.acceptedCount").value(1));
    }
}
