package com.flowforge.etl.api.source;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import com.flowforge.etl.api.security.SecurityConfiguration;

@WebMvcTest(SourceRegistryController.class)
@Import(SecurityConfiguration.class)
class SourceRegistryControllerTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private JdbcTemplate jdbc;

    @Test
    void sourceListRequiresAuthentication() throws Exception {
        mvc.perform(get("/api/sources"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void viewerCanReadSources() throws Exception {
        doReturn(List.of()).when(jdbc).query(anyString(), any(RowMapper.class));

        mvc.perform(get("/api/sources").with(user("viewer").roles("VIEWER")))
                .andExpect(status().isOk());
    }

    @Test
    void viewerCannotCreateSources() throws Exception {
        mvc.perform(post("/api/sources")
                        .with(user("viewer").roles("VIEWER"))
                        .contentType("application/json")
                        .content(validSourceJson()))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCanCreateCsvCashSource() throws Exception {
        doReturn(1).when(jdbc).update(anyString(), any(Object[].class));

        mvc.perform(post("/api/sources")
                        .with(user("admin").roles("ADMIN"))
                        .contentType("application/json")
                        .content(validSourceJson()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sourceCode").value("BNYM"))
                .andExpect(jsonPath("$.countryCode").value("GB"))
                .andExpect(jsonPath("$.enabled").value(true));
    }

    @Test
    void adminCannotRegisterUnsupportedTxtFormatYet() throws Exception {
        String json = validSourceJson().replace(".csv", ".txt");

        mvc.perform(post("/api/sources")
                        .with(user("admin").roles("ADMIN"))
                        .contentType("application/json")
                        .content(json))
                .andExpect(status().isBadRequest());
    }

    @Test
    void viewerCannotEnableOrDisableSources() throws Exception {
        mvc.perform(patch("/api/sources/BNYM/enabled")
                        .with(user("viewer").roles("VIEWER"))
                        .contentType("application/json")
                        .content("{\"enabled\":false}"))
                .andExpect(status().isForbidden());
    }

    private static String validSourceJson() {
        return """
                {
                  "sourceCode": "BNYM",
                  "displayName": "BNY Mellon UK",
                  "countryCode": "GB",
                  "functionalArea": "CASH",
                  "formatCode": "CASH_CSV_V1",
                  "fileExtension": ".csv",
                  "delimiter": ",",
                  "hasHeader": true
                }
                """;
    }
}
