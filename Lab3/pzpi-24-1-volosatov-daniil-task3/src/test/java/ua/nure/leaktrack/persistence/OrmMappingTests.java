package ua.nure.leaktrack.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.FetchType;
import jakarta.persistence.ManyToOne;
import java.lang.reflect.Modifier;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.hibernate.annotations.Generated;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.hibernate.boot.spi.MetadataImplementor;
import org.hibernate.generator.EventType;
import org.junit.jupiter.api.Test;
import ua.nure.leaktrack.persistence.entity.*;

import static org.assertj.core.api.Assertions.assertThat;

class OrmMappingTests {

    static final List<Class<?>> ENTITIES = List.of(
            Building.class, SubscriptionPlan.class, User.class, BuildingSubscription.class,
            UserBuildingAccess.class, Zone.class, DetectionRule.class, Device.class,
            Incident.class, IncidentStatusHistory.class, ResidentReport.class,
            SensorReading.class, WorkOrder.class, RepairRecord.class, DetectionEvidence.class);

    @Test
    void hibernateMappingsMatchAllApprovedColumnsAndKeysWithoutDatabaseAccess() {
        var registry = new StandardServiceRegistryBuilder()
                .applySetting("hibernate.dialect", "org.hibernate.dialect.PostgreSQLDialect")
                .applySetting("hibernate.boot.allow_jdbc_metadata_access", false)
                .applySetting("hibernate.hbm2ddl.auto", "none")
                .build();
        try {
            var sources = new MetadataSources(registry);
            ENTITIES.forEach(sources::addAnnotatedClass);
            var metadata = (MetadataImplementor) sources.buildMetadata();
            metadata.validate();
            var approved = ApprovedSchema.read();
            assertThat(metadata.getEntityBindings()).hasSize(15);
            for (var binding : metadata.getEntityBindings()) {
                var table = binding.getTable();
                var expected = approved.get(table.getName());
                assertThat(expected).as(table.getName()).isNotNull();
                assertThat(table.getSchema()).isEqualTo("public");
                Map<String, ApprovedSchema.ColumnSpec> mapped = new LinkedHashMap<>();
                for (var column : table.getColumns()) {
                    mapped.put(column.getName(), new ApprovedSchema.ColumnSpec(
                            ApprovedSchema.normalizeType(column.getSqlType(metadata)), column.isNullable(), null));
                }
                assertThat(mapped.keySet()).isEqualTo(expected.columns().keySet());
                expected.columns().forEach((name, spec) -> {
                    assertThat(mapped.get(name).type()).as(table.getName() + "." + name).isEqualTo(spec.type());
                    assertThat(mapped.get(name).nullable()).as(table.getName() + "." + name).isEqualTo(spec.nullable());
                });
                var primaryKey = expected.keys().stream()
                        .filter(key -> key.kind().equals("PRIMARY KEY")).findFirst().orElseThrow();
                assertThat(table.getPrimaryKey().getColumns().stream().map(org.hibernate.mapping.Column::getName))
                        .containsExactlyElementsOf(primaryKey.columns());
                Map<String, List<String>> uniqueKeys = new LinkedHashMap<>();
                table.getUniqueKeys().forEach((name, key) ->
                        uniqueKeys.put(name, key.getColumns().stream().map(org.hibernate.mapping.Column::getName).toList()));
                Map<String, List<String>> expectedUnique = new LinkedHashMap<>();
                expected.keys().stream().filter(key -> key.kind().equals("UNIQUE"))
                        .forEach(key -> expectedUnique.put(key.name(), key.columns()));
                assertThat(uniqueKeys).isEqualTo(expectedUnique);
                Map<String, ApprovedSchema.KeySpec> foreignKeys = new LinkedHashMap<>();
                table.getForeignKeyCollection().forEach(key -> foreignKeys.put(key.getName(),
                        new ApprovedSchema.KeySpec(key.getName(), "FOREIGN KEY",
                                key.getColumns().stream().map(org.hibernate.mapping.Column::getName).toList(),
                                key.getReferencedTable().getName(),
                                key.getReferencedTable().getPrimaryKey().getColumns().stream()
                                        .map(org.hibernate.mapping.Column::getName).toList())));
                Map<String, ApprovedSchema.KeySpec> expectedForeign = new LinkedHashMap<>();
                expected.keys().stream().filter(key -> key.kind().equals("FOREIGN KEY"))
                        .forEach(key -> expectedForeign.put(key.name(), key));
                assertThat(foreignKeys).isEqualTo(expectedForeign);
            }
        } finally {
            StandardServiceRegistryBuilder.destroy(registry);
        }
    }

    @Test
    void databaseTimestampDefaultsAreOmittedFromInsertsAndRetrieved() throws Exception {
        for (var field : List.of(User.class.getDeclaredField("userCreatedAt"),
                Incident.class.getDeclaredField("incidentCreatedAt"),
                ResidentReport.class.getDeclaredField("reportCreatedAt"))) {
            assertThat(field.getAnnotation(Column.class).insertable()).isFalse();
            assertThat(field.getAnnotation(Generated.class).event()).containsExactly(EventType.INSERT);
            assertThat(field.getAnnotation(Generated.class).writable()).isFalse();
        }
    }

    @Test
    void verifierIsScalarAndRelationshipsAreLazyWithoutCascades() throws Exception {
        var verifier = RepairRecord.class.getDeclaredField("repairVerifiedBy");
        assertThat(verifier.getType()).isEqualTo(UUID.class);
        assertThat(verifier.getAnnotation(Column.class).nullable()).isTrue();
        assertThat(verifier.getAnnotation(ManyToOne.class)).isNull();
        for (Class<?> entity : ENTITIES) {
            assertThat(Modifier.isProtected(entity.getDeclaredConstructor().getModifiers())).isTrue();
            for (var field : entity.getDeclaredFields()) {
                var relationship = field.getAnnotation(ManyToOne.class);
                if (relationship != null) {
                    assertThat(relationship.fetch()).isEqualTo(FetchType.LAZY);
                    assertThat(relationship.cascade()).isEmpty();
                }
            }
        }
    }
}