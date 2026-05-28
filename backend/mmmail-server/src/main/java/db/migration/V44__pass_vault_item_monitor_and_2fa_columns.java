package db.migration;

import com.mmmail.server.migration.SqlScriptMigrationSupport;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

public class V44__pass_vault_item_monitor_and_2fa_columns extends BaseJavaMigration {

    @Override
    public void migrate(Context context) {
        Connection connection = context.getConnection();
        SqlScriptMigrationSupport.addColumnIfMissing(connection, "pass_vault_item", "monitor_excluded", "tinyint not null default 0");
        SqlScriptMigrationSupport.addColumnIfMissing(connection, "pass_vault_item", "two_factor_issuer", "varchar(128) null");
        SqlScriptMigrationSupport.addColumnIfMissing(connection, "pass_vault_item", "two_factor_account_name", "varchar(254) null");
        SqlScriptMigrationSupport.addColumnIfMissing(connection, "pass_vault_item", "two_factor_secret_ciphertext", "varchar(512) null");
        SqlScriptMigrationSupport.addColumnIfMissing(connection, "pass_vault_item", "two_factor_algorithm", "varchar(16) null");
        SqlScriptMigrationSupport.addColumnIfMissing(connection, "pass_vault_item", "two_factor_digits", "int null");
        SqlScriptMigrationSupport.addColumnIfMissing(connection, "pass_vault_item", "two_factor_period_seconds", "int null");
        execute(connection, "update pass_vault_item set monitor_excluded = 0 where monitor_excluded is null");
        execute(connection, """
                update system_release_metadata
                set schema_version = '44',
                    updated_at = current_timestamp
                where id = 1
                """);
    }

    private void execute(Connection connection, String sql) {
        try (Statement statement = connection.createStatement()) {
            statement.execute(sql);
        } catch (SQLException exception) {
            throw new IllegalStateException("Failed to execute V44 migration SQL: " + sql, exception);
        }
    }
}
