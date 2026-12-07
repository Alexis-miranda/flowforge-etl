package com.flowforge.etl.api.security;

import com.flowforge.etl.application.pipeline.ListPipelines;
import com.flowforge.etl.application.query.GetExecutionStatistics;
import com.flowforge.etl.application.query.SearchExecutions;
import com.flowforge.etl.application.request.PipelineExecutionRequest;
import com.flowforge.etl.cash.execution.CashPipelineDescriptor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import com.flowforge.etl.api.execution.ExecutionController;
import com.flowforge.etl.api.execution.ExecutionQueryService;
import com.flowforge.etl.api.execution.PipelineController;
import com.flowforge.etl.api.system.SystemController;
import com.flowforge.etl.api.system.SystemInfoService;
import com.flowforge.etl.api.upload.CsvUploadService;
import com.flowforge.etl.api.upload.UploadController;
import com.flowforge.etl.api.user.UserAdministrationController;
import com.flowforge.etl.api.user.UserAdministrationService;

/**
 * The API's authorization matrix, checked against the real {@link SecurityConfiguration}.
 * Each row is one endpoint and the status each caller must get. Use cases are mocked, so a
 * 2xx/4xx here is decided by security and request mapping, not by data.
 */
@WebMvcTest({
        ExecutionController.class,
        UploadController.class,
        PipelineController.class,
        SystemController.class,
        AuthController.class,
        UserAdministrationController.class
})
@Import(SecurityConfiguration.class)
@TestPropertySource(properties = "flowforge.demo.username=demo")
class ApiSecurityTest {

    private static final String EXECUTION_ID = "6f1d3c1e-7a51-4c8b-9a8e-1f2d3c4b5a69";

    @Autowired
    private MockMvc mvc;

    @MockitoBean private JdbcTemplate jdbc;
    @MockitoBean private SearchExecutions searchExecutions;
    @MockitoBean private GetExecutionStatistics executionStatistics;
    @MockitoBean private ExecutionQueryService queryService;
    @MockitoBean private CsvUploadService uploadService;
    @MockitoBean private ListPipelines listPipelines;
    @MockitoBean private SystemInfoService systemInfo;
    @MockitoBean private UserAdministrationService users;

    @BeforeEach
    void stubDetailLookups() throws Exception {
        UUID id = UUID.fromString(EXECUTION_ID);
        var status = new ExecutionQueryService.ExecutionStatus(
                EXECUTION_ID, "cash-etl", "SUCCEEDED", null, null,
                null, null, null, "input.csv", 0, 0, 0);
        when(queryService.findStatus(id)).thenReturn(Optional.of(status));
        when(queryService.findSteps(id)).thenReturn(Optional.of(
                new ExecutionQueryService.ExecutionSteps(EXECUTION_ID, "SUCCEEDED", List.of())));
        when(queryService.findCashRecords(id)).thenReturn(Optional.of(
                new ExecutionQueryService.ExecutionCashRecords(EXECUTION_ID, "input.csv", List.of())));
        when(queryService.findRejectedRecords(id)).thenReturn(Optional.of(
                new ExecutionQueryService.ExecutionRejectedRecords(EXECUTION_ID, "input.csv", List.of())));
        when(listPipelines.find("cash")).thenReturn(Optional.of(
                new ListPipelines.PipelineOverview(
                        CashPipelineDescriptor.DESCRIPTOR, null)));
        when(uploadService.upload(anyString(), any(), any())).thenReturn(new PipelineExecutionRequest(
                UUID.fromString(EXECUTION_ID), "cash", Map.of("input", "x.csv"), Instant.EPOCH));
    }

    /**
     * Columns: method, path, anonymous, VIEWER, ADMIN. The PUT password row targets the
     * VIEWER's own account; another user's password is covered separately below.
     */
    @ParameterizedTest(name = "{0} {1}: anonymous={2}, viewer={3}, admin={4}")
    @CsvSource({
            "GET,    /api/auth/me,                                         401, 200, 200",
            "GET,    /api/executions,                                      401, 200, 200",
            "GET,    /api/executions/statistics,                           401, 200, 200",
            "GET,    /api/executions/" + EXECUTION_ID + ",                 401, 200, 200",
            "GET,    /api/executions/" + EXECUTION_ID + "/steps,           401, 200, 200",
            "GET,    /api/executions/" + EXECUTION_ID + "/records?kind=accepted, 401, 200, 200",
            "GET,    /api/executions/" + EXECUTION_ID + "/records?kind=rejected, 401, 200, 200",
            "GET,    /api/executions/" + EXECUTION_ID + "/cash-records,    401, 404, 404",
            "GET,    /api/pipelines,                                       401, 200, 200",
            "GET,    /api/pipelines/cash,                                  401, 200, 200",
            "GET,    /api/system/info,                                     401, 200, 200",
            "POST,   /api/uploads,                                         401, 403, 202",
            "POST,   /api/executions,                                      401, 403, 403",
            "GET,    /api/users,                                           401, 403, 200",
            "POST,   /api/users,                                           401, 403, 201",
            "PATCH,  /api/users/someone/enabled,                           401, 403, 200",
            "PATCH,  /api/users/someone,                                   401, 403, 200",
            "PUT,    /api/users/viewer/password,                           401, 204, 204",
            "DELETE, /api/executions/" + EXECUTION_ID + ",                 401, 403, 403",
            "GET,    /api/unknown,                                         401, 403, 403"
    })
    void authorizationMatrix(String method, String path, int anonymous, int viewer, int admin)
            throws Exception {
        mvc.perform(call(method, path)).andExpect(status().is(anonymous));
        mvc.perform(call(method, path).with(user("viewer").roles("VIEWER"))).andExpect(status().is(viewer));
        mvc.perform(call(method, path).with(user("admin").roles("ADMIN"))).andExpect(status().is(admin));
    }

    @Test
    void viewerCannotChangeAnotherUsersPassword() throws Exception {
        mvc.perform(call("PUT", "/api/users/admin/password").with(user("viewer").roles("VIEWER")))
                .andExpect(status().isForbidden());
        verify(users, never()).changePassword(anyString(), anyString());
    }

    @Test
    void sharedDemoAccountCannotChangeItsOwnPassword() throws Exception {
        mvc.perform(call("PUT", "/api/users/demo/password").with(user("demo").roles("VIEWER")))
                .andExpect(status().isForbidden());
        verify(users, never()).changePassword(anyString(), anyString());

        mvc.perform(call("PUT", "/api/users/demo/password").with(user("admin").roles("ADMIN")))
                .andExpect(status().isNoContent());
    }

    @Test
    void healthEndpointIsPublic() throws Exception {
        // The web slice has no actuator, so the route is unmapped (404), but security lets
        // it through instead of answering 401.
        mvc.perform(call("GET", "/actuator/health"))
                .andExpect(result -> org.junit.jupiter.api.Assertions.assertNotEquals(
                        401, result.getResponse().getStatus()));
    }

    @Test
    void uploadReturnsLocationOfTheQueuedExecution() throws Exception {
        mvc.perform(call("POST", "/api/uploads").with(user("admin").roles("ADMIN")))
                .andExpect(status().isAccepted())
                .andExpect(header().string("Location", "/api/executions/" + EXECUTION_ID))
                .andExpect(jsonPath("$.status").value("QUEUED"));
    }

    @Test
    void unknownExecutionIsNotFoundAsProblemDetail() throws Exception {
        mvc.perform(call("GET", "/api/executions/" + UUID.randomUUID()).with(user("viewer").roles("VIEWER")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.detail").value("Execution request not found"))
                .andExpect(jsonPath("$.error").doesNotExist());
    }

    @Test
    void unsupportedMethodOnAPermittedRouteIsAClientErrorNotA500() throws Exception {
        // /api/users/** is open to ADMIN for every method, so this reaches Spring MVC.
        mvc.perform(call("POST", "/api/users/someone/enabled").with(user("admin").roles("ADMIN")))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.status").value(405));
    }

    @Test
    void malformedExecutionIdIsBadRequest() throws Exception {
        mvc.perform(call("GET", "/api/executions/not-a-uuid").with(user("viewer").roles("VIEWER")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void unknownRecordKindIsBadRequest() throws Exception {
        mvc.perform(call("GET", "/api/executions/" + EXECUTION_ID + "/records?kind=other")
                        .with(user("viewer").roles("VIEWER")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void csvUploadCorsPreflightAllowsSourceCodeHeader() throws Exception {
        mvc.perform(options("/api/uploads")
                        .header("Origin", "http://localhost:5173")
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers",
                                "authorization,content-type,x-file-name,x-source-code"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"))
                .andExpect(header().exists("Access-Control-Allow-Headers"));
    }

    @Test
    void passwordChangeCorsPreflightAllowsPut() throws Exception {
        mvc.perform(options("/api/users/viewer/password")
                        .header("Origin", "http://localhost:5173")
                        .header("Access-Control-Request-Method", "PUT"))
                .andExpect(status().isOk());
    }

    /** Builds a request with a body that the endpoint accepts, so only security decides. */
    private static MockHttpServletRequestBuilder call(String method, String path) {
        MockHttpServletRequestBuilder builder = request(HttpMethod.valueOf(method), path);
        if (path.equals("/api/uploads")) {
            return builder.header("X-File-Name", "input.csv").contentType("text/csv")
                    .content("accountCode,adjustmentId,currency,amount\n");
        }
        String body = switch (path.replaceAll(".*/", "")) {
            case "users" -> "{\"username\":\"newviewer\",\"password\":\"LongPassword123!\",\"role\":\"VIEWER\"}";
            case "enabled" -> "{\"enabled\":false}";
            case "someone" -> "{\"role\":\"VIEWER\"}";
            case "password" -> "{\"password\":\"AnotherLongPassword1!\"}";
            default -> null;
        };
        return body == null ? builder : builder.contentType(MediaType.APPLICATION_JSON).content(body);
    }
}
