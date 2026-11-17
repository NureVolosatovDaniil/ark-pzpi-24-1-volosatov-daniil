package ua.nure.leaktrack.persistence;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/** Reads the approved export as a contract; never executes its DDL. */
final class ApprovedSchema {

    record ColumnSpec(String type, boolean nullable, String defaultValue) {
    }

    record KeySpec(String name, String kind, List<String> columns,
                   String referencedTable, List<String> referencedColumns) {
    }

    record TableSpec(String name, Map<String, ColumnSpec> columns, List<KeySpec> keys) {
    }

    private static final Pattern TABLE = Pattern.compile(
            "CREATE TABLE public\\.\"?(\\w+)\"?\\s*\\((.*?)\\);", Pattern.DOTALL);
    private static final Pattern COLUMN = Pattern.compile(
            "^(\\w+)\\s+(uuid|varchar\\(\\d+\\)|numeric\\(\\d+,\\s*\\d+\\)"
                    + "|int4|bool|jsonb|text|date|timestamptz)\\s+(.*)$");
    private static final Pattern KEY = Pattern.compile(
            "CONSTRAINT (\\w+) (PRIMARY KEY|UNIQUE|FOREIGN KEY) \\(([^)]+)\\)"
                    + "(?: REFERENCES public\\.\"?(\\w+)\"?\\(([^)]+)\\))?");

    private ApprovedSchema() {
    }

    static Map<String, TableSpec> read() {
        Path directory = Path.of("").toAbsolutePath();
        while (directory != null) {
            Path export = directory.resolve("docs/database/schema.sql");
            if (Files.isRegularFile(export)) {
                try {
                    return parse(Files.readString(export));
                } catch (IOException exception) {
                    throw new IllegalStateException("Cannot read approved schema export", exception);
                }
            }
            directory = directory.getParent();
        }
        throw new IllegalStateException("Run tests from the repository containing docs/database/schema.sql");
    }

    private static Map<String, TableSpec> parse(String sql) {
        Map<String, TableSpec> tables = new LinkedHashMap<>();
        var tableMatcher = TABLE.matcher(sql);
        while (tableMatcher.find()) {
            String name = tableMatcher.group(1);
            Map<String, ColumnSpec> columns = new LinkedHashMap<>();
            List<KeySpec> keys = new ArrayList<>();
            for (String line : tableMatcher.group(2).lines().toList()) {
                String definition = line.strip().replaceFirst(",$", "");
                var column = COLUMN.matcher(definition);
                if (column.matches()) {
                    String suffix = column.group(3);
                    String defaultValue = null;
                    if (suffix.startsWith("DEFAULT ")) {
                        defaultValue = suffix.substring(8).replaceFirst("\\s+(NOT NULL|NULL)$", "");
                    }
                    columns.put(column.group(1), new ColumnSpec(
                            normalizeType(column.group(2)), !suffix.contains("NOT NULL"), defaultValue));
                } else {
                    var key = KEY.matcher(definition);
                    if (key.matches()) {
                        keys.add(new KeySpec(key.group(1), key.group(2), names(key.group(3)),
                                key.group(4), key.group(5) == null ? List.of() : names(key.group(5))));
                    } else if (!definition.isEmpty() && !definition.startsWith("CONSTRAINT chk_user_role CHECK")) {
                        throw new IllegalStateException("Unrecognized schema definition: " + definition);
                    }
                }
            }
            tables.put(name, new TableSpec(name, columns, keys));
        }
        assertThat(tables).as("approved table count").hasSize(14);
        return tables;
    }

    private static List<String> names(String value) {
        return Pattern.compile(",\\s*").splitAsStream(value).map(String::strip).toList();
    }

    static String normalizeType(String type) {
        return type.toLowerCase().replace("character varying", "varchar").replace(" ", "")
                .replace("integer", "int4").replace("boolean", "bool")
                .replaceAll("timestamp(?:\\(\\d+\\))?withtimezone", "timestamptz");
    }

    static void assertDatabaseMatches(JdbcTemplate jdbc) {
        Map<String, TableSpec> tables = read();
        for (TableSpec table : tables.values()) {
            Map<String, ColumnSpec> actual = new LinkedHashMap<>();
            jdbc.query("""
                    SELECT column_name, udt_name, character_maximum_length,
                           numeric_precision, numeric_scale, is_nullable, column_default
                    FROM information_schema.columns
                    WHERE table_schema = 'public' AND table_name = ?
                    ORDER BY ordinal_position
                    """, rs -> {
                String type = rs.getString("udt_name");
                if ("varchar".equals(type)) {
                    type += "(" + rs.getInt("character_maximum_length") + ")";
                } else if ("numeric".equals(type)) {
                    type += "(" + rs.getInt("numeric_precision") + "," + rs.getInt("numeric_scale") + ")";
                }
                actual.put(rs.getString("column_name"), new ColumnSpec(
                        type, "YES".equals(rs.getString("is_nullable")), rs.getString("column_default")));
            }, table.name());
            assertThat(actual.keySet()).as(table.name() + " columns").isEqualTo(table.columns().keySet());
            table.columns().forEach((name, expected) -> {
                ColumnSpec observed = actual.get(name);
                assertThat(observed.type()).as(table.name() + "." + name + " type").isEqualTo(expected.type());
                assertThat(observed.nullable()).as(table.name() + "." + name + " nullable")
                        .isEqualTo(expected.nullable());
                if (expected.defaultValue() == null) {
                    assertThat(observed.defaultValue()).as(table.name() + "." + name + " default").isNull();
                } else {
                    assertThat(observed.defaultValue()).as(table.name() + "." + name + " default")
                            .isEqualToIgnoringCase(expected.defaultValue());
                }
            });
        }
        jdbc.execute((Connection connection) -> {
            var metadata = connection.getMetaData();
            assertThat(metadata.getDatabaseProductName()).isEqualTo("PostgreSQL");
            for (TableSpec table : tables.values()) {
                List<String> primaryKey = new ArrayList<>();
                try (ResultSet rs = metadata.getPrimaryKeys(null, "public", table.name())) {
                    while (rs.next()) {
                        assertThat(rs.getString("PK_NAME")).isEqualTo(table.keys().stream()
                                .filter(key -> key.kind().equals("PRIMARY KEY")).findFirst().orElseThrow().name());
                        primaryKey.add(rs.getString("COLUMN_NAME"));
                    }
                }
                KeySpec expectedPk = table.keys().stream()
                        .filter(key -> key.kind().equals("PRIMARY KEY")).findFirst().orElseThrow();
                assertThat(primaryKey).as(table.name() + " primary key").containsExactlyElementsOf(expectedPk.columns());

                Map<String, List<String>> uniqueIndexes = new LinkedHashMap<>();
                try (ResultSet rs = metadata.getIndexInfo(null, "public", table.name(), true, false)) {
                    while (rs.next()) {
                        String index = rs.getString("INDEX_NAME");
                        String column = rs.getString("COLUMN_NAME");
                        if (index != null && column != null && !index.equals(expectedPk.name())) {
                            uniqueIndexes.computeIfAbsent(index, ignored -> new ArrayList<>()).add(column);
                        }
                    }
                }
                Map<String, List<String>> expectedUnique = new LinkedHashMap<>();
                table.keys().stream().filter(key -> key.kind().equals("UNIQUE"))
                        .forEach(key -> expectedUnique.put(key.name(), key.columns()));
                assertThat(uniqueIndexes).as(table.name() + " unique constraints").isEqualTo(expectedUnique);

                Map<String, KeySpec> foreignKeys = new LinkedHashMap<>();
                try (ResultSet rs = metadata.getImportedKeys(null, "public", table.name())) {
                    while (rs.next()) {
                        String name = rs.getString("FK_NAME");
                        foreignKeys.put(name, new KeySpec(name, "FOREIGN KEY",
                                List.of(rs.getString("FKCOLUMN_NAME")), rs.getString("PKTABLE_NAME"),
                                List.of(rs.getString("PKCOLUMN_NAME"))));
                        assertThat(rs.getString("PKTABLE_SCHEM")).isEqualTo("public");
                    }
                }
                Map<String, KeySpec> expectedForeign = new LinkedHashMap<>();
                table.keys().stream().filter(key -> key.kind().equals("FOREIGN KEY"))
                        .forEach(key -> expectedForeign.put(key.name(), key));
                assertThat(foreignKeys).as(table.name() + " foreign keys").isEqualTo(expectedForeign);
            }
            return null;
        });
        String roleCheck = jdbc.queryForObject("""
                SELECT pg_get_constraintdef(c.oid)
                FROM pg_constraint c
                JOIN pg_class t ON t.oid = c.conrelid
                JOIN pg_namespace n ON n.oid = t.relnamespace
                WHERE n.nspname = 'public' AND t.relname = 'user' AND c.conname = 'chk_user_role'
                """, String.class);
        assertThat(roleCheck).contains("user_role");
        var allowedRoles = Pattern.compile("'([A-Z]+)'").matcher(roleCheck).results()
                .map(match -> match.group(1)).toList();
        assertThat(allowedRoles).containsExactlyInAnyOrder("RESIDENT", "DISPATCHER", "TECHNICIAN", "ADMINISTRATOR");
    }
}