package org.finos.vuu.layoutserver.dto.request;

import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class LayoutRequestDto {

    /**
     * The definition of the layout as an arbitrary JSON structure, describing all required
     * components
     */
    @NotNull(message = "Definition must not be null")
    private ObjectNode definition;

    @NotNull(message = "Metadata must not be null")
    @Valid
    private MetadataRequestDto metadata;
}
