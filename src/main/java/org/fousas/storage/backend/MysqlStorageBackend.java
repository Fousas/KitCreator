package org.fousas.storage.backend;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import org.fousas.storage.KitStorageService;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Locale;
import java.util.logging.Level;

public final class MysqlStorageBackend implements StorageBackend {
    private final JavaPlugin plugin;
    private final HikariDataSource dataSource;
    private final String tableName;

    public MysqlStorageBackend(JavaPlugin plugin) {
        this.plugin = plugin;
        this.tableName = sanitizeTableName(plugin.getConfig().getString("storage.mysql.table-prefix", "kitcreator_")
                + "storages");

        HikariConfig config = new HikariConfig();
        config.setJdbcUrl(plugin.getConfig().getString("storage.mysql.jdbc-url", "jdbc:mariadb://localhost:3306/kitcreator"));
        config.setUsername(plugin.getConfig().getString("storage.mysql.username", "kitcreator"));
        config.setPassword(plugin.getConfig().getString("storage.mysql.password", ""));
        config.setMaximumPoolSize(Math.max(1, plugin.getConfig().getInt("storage.mysql.pool-size", 5)));
        config.setPoolName("KitCreator");
        config.addDataSourceProperty("cachePrepStmts", "true");
        config.addDataSourceProperty("prepStmtCacheSize", "250");
        config.addDataSourceProperty("prepStmtCacheSqlLimit", "2048");
        this.dataSource = new HikariDataSource(config);

        initialize();
    }

    @Override
    public String name() {
        return "mysql";
    }

    @Override
    public boolean shared() {
        return true;
    }

    @Override
    public YamlConfiguration load() {
        YamlConfiguration combined = new YamlConfiguration();
        String sql = "SELECT payload FROM " + tableName;
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet resultSet = statement.executeQuery()) {
            while (resultSet.next()) {
                StorageYamlCodec.mergeTowns(combined, StorageYamlCodec.fromPayload(resultSet.getString("payload")));
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not load kit storages from MySQL.", exception);
        }
        return combined;
    }

    @Override
    public void saveAll(List<KitStorageService.StorageSnapshot> snapshots) {
        saveDirty(snapshots);
    }

    @Override
    public void saveDirty(List<KitStorageService.StorageSnapshot> snapshots) {
        if (snapshots.isEmpty()) {
            return;
        }

        String sql = "INSERT INTO " + tableName + " (town_id, payload, updated_at) VALUES (?, ?, ?) "
                + "ON DUPLICATE KEY UPDATE payload = VALUES(payload), updated_at = VALUES(updated_at)";
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            connection.setAutoCommit(false);
            long now = System.currentTimeMillis();
            for (KitStorageService.StorageSnapshot snapshot : snapshots) {
                statement.setString(1, snapshot.townId().toString());
                statement.setString(2, StorageYamlCodec.toPayload(snapshot));
                statement.setLong(3, now);
                statement.addBatch();
            }
            statement.executeBatch();
            connection.commit();
        } catch (SQLException exception) {
            plugin.getLogger().log(Level.SEVERE, "Could not save kit storages to MySQL.", exception);
        }
    }

    @Override
    public void close() {
        dataSource.close();
    }

    private void initialize() {
        String sql = "CREATE TABLE IF NOT EXISTS " + tableName + " ("
                + "town_id CHAR(36) NOT NULL PRIMARY KEY,"
                + "payload MEDIUMTEXT NOT NULL,"
                + "updated_at BIGINT NOT NULL"
                + ") CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci";
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement()) {
            statement.executeUpdate(sql);
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not initialize MySQL storage table.", exception);
        }
    }

    private String sanitizeTableName(String input) {
        String sanitized = input.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_]", "_");
        if (sanitized.isBlank()) {
            return "kitcreator_storages";
        }
        return sanitized;
    }
}
