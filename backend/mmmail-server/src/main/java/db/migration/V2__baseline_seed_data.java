package db.migration;

import com.mmmail.server.migration.SqlScriptMigrationSupport;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Locale;
import java.util.Map;

public class V2__baseline_seed_data extends BaseJavaMigration {

    private static final String SEED_ENV = "MMMAIL_BASELINE_SEED_DATA_ENABLED";
    private static final String SEED_PROPERTY = "mmmail.baseline.seed-data.enabled";

    @Override
    public void migrate(Context context) {
        Connection connection = context.getConnection();
        if (seedDataEnabled(context, connection)) {
            SqlScriptMigrationSupport.execute(connection, "data.sql");
        }
    }

    private static boolean seedDataEnabled(Context context, Connection connection) {
        String configured = configuredSeedValue(context);
        if (configured != null) {
            return Boolean.parseBoolean(configured);
        }
        return isInMemoryTestDatabase(connection);
    }

    private static String configuredSeedValue(Context context) {
        Map<String, String> placeholders = context.getConfiguration().getPlaceholders();
        String placeholderValue = placeholders.get(SEED_PROPERTY);
        if (hasText(placeholderValue)) {
            return placeholderValue;
        }
        String propertyValue = System.getProperty(SEED_PROPERTY);
        if (hasText(propertyValue)) {
            return propertyValue;
        }
        String legacyPropertyValue = System.getProperty(SEED_ENV);
        if (hasText(legacyPropertyValue)) {
            return legacyPropertyValue;
        }
        String envValue = System.getenv(SEED_ENV);
        return hasText(envValue) ? envValue : null;
    }

    private static boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }

    private static boolean isInMemoryTestDatabase(Connection connection) {
        try {
            String product = connection.getMetaData().getDatabaseProductName();
            return product != null && product.toLowerCase(Locale.ROOT).contains("h2");
        } catch (SQLException exception) {
            throw new IllegalStateException("Unable to inspect database product for baseline seed policy", exception);
        }
    }
}
