package org.finos.vuu.layoutserver.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import java.time.LocalDate;
import java.util.UUID;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
@Entity
public class Metadata {

    @Id
    @Column(columnDefinition = "BINARY(16)")
    private UUID id;

    @Embedded
    private BaseMetadata baseMetadata;

    private final LocalDate created = LocalDate.now();

    private LocalDate updated;
}
