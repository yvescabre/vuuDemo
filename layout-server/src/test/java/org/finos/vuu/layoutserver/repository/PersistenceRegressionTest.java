package org.finos.vuu.layoutserver.repository;

import com.fasterxml.jackson.databind.node.ObjectNode;
import org.finos.vuu.layoutserver.model.ApplicationLayout;
import org.finos.vuu.layoutserver.model.BaseMetadata;
import org.finos.vuu.layoutserver.model.Layout;
import org.finos.vuu.layoutserver.model.Metadata;
import org.finos.vuu.layoutserver.utils.ObjectNodeConverter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Covers the JPA mappings most affected by the Hibernate 6 / H2 upgrade: the JSON column written through
 * an AttributeConverter, the CLOB (@Lob) column inside an embeddable, and the binary UUID identifier.
 */
// The configured H2 URL declares NON_KEYWORDS=GROUP,USER, which the entities rely on, so the test
// datasource must not be replaced.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
class PersistenceRegressionTest {

    private static final ObjectNodeConverter CONVERTER = new ObjectNodeConverter();

    @Autowired
    private LayoutRepository layoutRepository;
    @Autowired
    private ApplicationLayoutRepository applicationLayoutRepository;

    @Test
    void layout_jsonDefinitionAndLobScreenshot_roundTripUnchanged() {
        ObjectNode definition = CONVERTER.convertToEntityAttribute(
                "{\"id\":\"main-tabs\",\"children\":[{\"id\":\"tab-1\",\"type\":\"Stack\"}]}");
        String largeScreenshot = "data:image/png;base64," + "a".repeat(100_000);

        BaseMetadata baseMetadata = new BaseMetadata();
        baseMetadata.setName("Name");
        baseMetadata.setGroup("Group");
        baseMetadata.setUser("User");
        baseMetadata.setScreenshot(largeScreenshot);

        Layout layout = new Layout();
        layout.setMetadata(Metadata.builder().baseMetadata(baseMetadata).build());
        layout.setDefinition(definition);
        UUID id = UUID.randomUUID();
        layout.setId(id);

        layoutRepository.save(layout);

        Layout persisted = layoutRepository.findById(id).orElseThrow();

        assertThat(persisted.getId()).isEqualTo(id);
        assertThat(persisted.getDefinition()).isEqualTo(definition);
        assertThat(persisted.getMetadata().getId()).isEqualTo(id);
        assertThat(persisted.getMetadata().getBaseMetadata().getScreenshot()).isEqualTo(largeScreenshot);
        assertThat(persisted.getMetadata().getCreated()).isNotNull();
    }

    @Test
    void applicationLayout_jsonDefinition_roundTripUnchanged() {
        ObjectNode definition = CONVERTER.convertToEntityAttribute(
                "{\"themeMode\":\"light\",\"layout\":{\"id\":\"root\"}}");

        applicationLayoutRepository.save(new ApplicationLayout("user", definition));

        ApplicationLayout persisted = applicationLayoutRepository.findById("user").orElseThrow();

        assertThat(persisted.getUsername()).isEqualTo("user");
        assertThat(persisted.getDefinition()).isEqualTo(definition);
    }

    @Test
    void deleteById_entityDoesNotExist_isSilentSoServiceLayerMustCheckExistence() {
        UUID unknownId = UUID.randomUUID();

        assertThat(layoutRepository.existsById(unknownId)).isFalse();

        layoutRepository.deleteById(unknownId);

        assertThat(layoutRepository.existsById(unknownId)).isFalse();
    }
}
