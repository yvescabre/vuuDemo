package org.finos.vuu.layoutserver.integration;

import com.fasterxml.jackson.databind.node.ObjectNode;
import org.finos.vuu.layoutserver.model.ApplicationLayout;
import org.finos.vuu.layoutserver.model.BaseMetadata;
import org.finos.vuu.layoutserver.model.Layout;
import org.finos.vuu.layoutserver.model.Metadata;
import org.finos.vuu.layoutserver.repository.ApplicationLayoutRepository;
import org.finos.vuu.layoutserver.repository.LayoutRepository;
import org.finos.vuu.layoutserver.utils.ObjectNodeConverter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Regression coverage for behaviour that is only exercised by the Spring Boot 3 / Hibernate 6 stack:
 * the Springdoc OpenAPI endpoints, LOB and JSON column round trips and the Jakarta bean validation
 * wiring.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public class MigrationRegressionTest {

    private static final ObjectNodeConverter objectNodeConverter = new ObjectNodeConverter();

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private LayoutRepository layoutRepository;
    @Autowired
    private ApplicationLayoutRepository applicationLayoutRepository;

    @BeforeEach
    void cleanUp() {
        layoutRepository.deleteAll();
        applicationLayoutRepository.deleteAll();
    }

    @Test
    void openApiDocs_returns200DescribingBothControllers() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.openapi", is("3.1.0")))
                .andExpect(jsonPath("$.paths['/layouts']").exists())
                .andExpect(jsonPath("$.paths['/layouts/{id}']").exists())
                .andExpect(jsonPath("$.paths['/layouts/metadata']").exists())
                .andExpect(jsonPath("$.paths['/application-layouts']").exists());
    }

    @Test
    void swaggerUi_configuredPath_redirectsToSwaggerUi() throws Exception {
        mockMvc.perform(get("/swagger"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/swagger-ui/index.html"));
    }

    @Test
    void layout_largeScreenshotAndNestedDefinition_roundTripsThroughH2() throws Exception {
        String largeScreenshot = "x".repeat(100_000);
        String definition = "{\"id\":\"main-tabs\",\"children\":[{\"id\":\"nested\",\"props\":{\"count\":2}}]}";

        Layout layout = createLayout(UUID.randomUUID(), largeScreenshot, definition);

        Layout persisted = layoutRepository.findById(layout.getId()).orElseThrow();

        assertThat(persisted.getMetadata().getBaseMetadata().getScreenshot()).isEqualTo(largeScreenshot);
        assertThat(persisted.getDefinition())
                .isEqualTo(objectNodeConverter.convertToEntityAttribute(definition));

        mockMvc.perform(get("/layouts/{id}", layout.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.definition.children[0].props.count", is(2)))
                .andExpect(jsonPath("$.metadata.screenshot", is(largeScreenshot)));
    }

    @Test
    void applicationLayout_definition_roundTripsThroughH2() {
        ObjectNode definition = objectNodeConverter
                .convertToEntityAttribute("{\"key\":\"value\",\"nested\":{\"inner\":true}}");

        applicationLayoutRepository.save(new ApplicationLayout("user", definition));

        assertThat(applicationLayoutRepository.findById("user").orElseThrow().getDefinition())
                .isEqualTo(definition);
    }

    /**
     * The reserved words GROUP and USER are mapped as column names, which only works while the
     * NON_KEYWORDS setting stays on the H2 URL.
     */
    @Test
    void metadata_reservedWordColumns_areQueryable() throws Exception {
        createLayout(UUID.randomUUID(), "screenshot", "{\"id\":\"main-tabs\"}");

        mockMvc.perform(get("/layouts/metadata"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].group", is("Test Group")))
                .andExpect(jsonPath("$[0].user", is("Test User")));
    }

    private Layout createLayout(UUID id, String screenshot, String definition) {
        BaseMetadata baseMetadata = new BaseMetadata();
        baseMetadata.setName("Test Name");
        baseMetadata.setGroup("Test Group");
        baseMetadata.setScreenshot(screenshot);
        baseMetadata.setUser("Test User");

        Metadata metadata = new Metadata();
        metadata.setBaseMetadata(baseMetadata);

        Layout layout = new Layout();
        layout.setMetadata(metadata);
        layout.setId(id);
        layout.setDefinition(objectNodeConverter.convertToEntityAttribute(definition));

        return layoutRepository.save(layout);
    }
}
