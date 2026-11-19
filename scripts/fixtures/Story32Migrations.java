import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.*;
import java.util.*;
import org.flywaydb.core.Flyway;

/** 仅核验固定源码迁移，不执行 migrate/repair/clean；凭据只来自本进程环境。 */
class Story32Migrations {
    public static void main(String[] args) throws Exception {
        var result = new LinkedHashMap<String,Object>();
        try {
            String url = System.getenv("DB_URL");
            if (args.length != 1 || url == null
                    || !url.matches("jdbc:mysql://127\\.0\\.0\\.1:[0-9]+/club_events\\?.*"))
                throw new IllegalArgumentException();
            Path location = Path.of(args[0]).toAbsolutePath();
            Set<String> expected = new TreeSet<>();
            try (var files = Files.list(location)) {
                files.filter(p -> p.getFileName().toString().matches("V[0-9]+__.+\\.sql"))
                    .forEach(p -> expected.add(p.getFileName().toString()));
            }
            if (expected.isEmpty()) throw new IllegalStateException();
            var flyway = Flyway.configure().dataSource(url, System.getenv("DB_USERNAME"), System.getenv("DB_PASSWORD"))
                .locations("filesystem:" + location).failOnMissingLocations(true)
                .validateMigrationNaming(true).ignoreMigrationPatterns(new String[0]).cleanDisabled(true).load();
            var validation = flyway.validateWithResult();
            var info = flyway.info();
            var migrations = new ArrayList<Map<String,Object>>();
            Set<String> actual = new TreeSet<>();
            for (var migration : info.applied()) {
                var row = new LinkedHashMap<String,Object>();
                row.put("version", migration.getVersion() == null ? null : migration.getVersion().toString());
                row.put("script", migration.getScript());
                row.put("checksum", migration.getChecksum());
                row.put("resolvedChecksum", migration.getResolvedChecksum());
                row.put("success", !migration.getState().isFailed());
                migrations.add(row);actual.add(migration.getScript());
            }
            result.put("expectedScripts", expected);
            result.put("migrations", migrations);
            result.put("pending", info.pending().length);
            result.put("validationSuccessful", validation.validationSuccessful && info.pending().length == 0
                && actual.equals(expected) && migrations.size() == expected.size()
                && migrations.stream().allMatch(r -> Boolean.TRUE.equals(r.get("success"))));
            if (!validation.validationSuccessful) result.put("failure", "FLYWAY_VALIDATION_FAILED");
        } catch (Exception failure) {
            result.put("validationSuccessful", false);
            result.put("failure", "MIGRATION_CHECK_FAILED");
            result.put("exceptionType", failure.getClass().getSimpleName());
        }
        System.out.println("S32_MIGRATIONS=" + new ObjectMapper().writeValueAsString(result));
    }
}
