package com.flowforge.etl.api;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import com.flowforge.etl.core.repository.PipelineExecutionRepository;
import com.flowforge.etl.messaging.outbox.PipelineExecutionRequestOutbox;

import java.util.List;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ExecutionController.class)
@Import(SecurityConfiguration.class)
@TestPropertySource(properties = {
        "flowforge.api.upload-dir=target/test-uploads",
        "flowforge.api.output-dir=target/test-output",
        "flowforge.api.back-office-code=TEST",
        "flowforge.api.messaging.enabled=false"
})
class ApiSecurityTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ExecutionRequestService requestService;

    @MockitoBean
    private ExecutionQueryService queryService;

    @MockitoBean
    private PipelineExecutionRequestOutbox requestOutbox;

    @MockitoBean
    private PipelineExecutionRepository executionRepository;

    @Test
    void shouldRequireAuthenticationForExecutionHistory() throws Exception {
        mvc.perform(get("/api/executions"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void viewerCanReadExecutionHistory() throws Exception {
        when(queryService.findRecent(25)).thenReturn(List.of());

        mvc.perform(get("/api/executions").with(user("viewer").roles("VIEWER")))
                .andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = "viewer", roles = "VIEWER")
    void viewerCannotSubmitAnExecution() throws Exception {
        mvc.perform(post("/api/executions").with(user("viewer").roles("VIEWER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pipelineType\":\"cash\",\"parameters\":{}}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "viewer", roles = "VIEWER")
    void viewerCannotUploadCsvFiles() throws Exception {
        mvc.perform(post("/api/uploads").with(user("viewer").roles("VIEWER"))
                        .header("X-File-Name", "input.csv")
                        .contentType("text/csv")
                        .content("accountCode,currency,amount"))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCanReadExecutionHistory() throws Exception {
        when(queryService.findRecent(25)).thenReturn(List.of());

        mvc.perform(get("/api/executions").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk());
    }
}
