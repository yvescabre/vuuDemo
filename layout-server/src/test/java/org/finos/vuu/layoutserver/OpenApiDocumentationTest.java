package org.finos.vuu.layoutserver;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Verifies the Springdoc 2 (Spring Boot 3) starter still documents the REST API and serves Swagger UI on
 * the configured path.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OpenApiDocumentationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void apiDocs_returnsOpenApiDescriptionOfBothControllers() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.openapi", notNullValue()))
                .andExpect(jsonPath("$.paths['/layouts']", notNullValue()))
                .andExpect(jsonPath("$.paths['/layouts/{id}']", notNullValue()))
                .andExpect(jsonPath("$.paths['/layouts/metadata']", notNullValue()))
                .andExpect(jsonPath("$.paths['/application-layouts']", notNullValue()));
    }

    @Test
    void swaggerUi_configuredPath_redirectsToSwaggerUi() throws Exception {
        mockMvc.perform(get("/swagger"))
                .andExpect(status().is3xxRedirection());
    }
}
