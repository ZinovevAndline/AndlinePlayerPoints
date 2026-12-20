package org.black_ixx.playerpoints.manager;

import dev.rosewood.rosegarden.RosePlugin;
import dev.rosewood.rosegarden.config.RoseConfig;
import dev.rosewood.rosegarden.database.DataMigration;
import dev.rosewood.rosegarden.database.DatabaseConnector;
import dev.rosewood.rosegarden.database.MySQLConnector;
import dev.rosewood.rosegarden.manager.AbstractDataManager;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.ResultSet;
import java.sql.Connection;
import java.sql.SQLException;
import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.ConcurrentHashMap;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.black_ixx.playerpoints.models.SortedPlayer;
import org.black_ixx.playerpoints.models.Tuple;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;
import org.bukkit.event.EventHandler;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerJoinEvent;

/** PlayerPoints 3.3.0, ANDLINE fork. Laravel owns the schema, UUIDs and names. */
public class DataManager extends AbstractDataManager implements Listener {
    private volatile boolean ready;
    // Display snapshots only. No API read or mutation uses these values.
    private final Cache<UUID, Integer> display = CacheBuilder.newBuilder()
            .maximumSize(4096).expireAfterWrite(5, TimeUnit.SECONDS).build();
    private final Cache<UUID, Boolean> recent = CacheBuilder.newBuilder()
            .maximumSize(4096).expireAfterWrite(1, TimeUnit.SECONDS).build();
    private final Set<UUID> loading = ConcurrentHashMap.newKeySet();

    public DataManager(RosePlugin rosePlugin) {
        super(rosePlugin);
        Bukkit.getPluginManager().registerEvents(this, rosePlugin);
    }

    @Override
    public void reload() {
        disable();
        // super.reload() also creates a migrations table and can fall back to SQLite.
        RoseConfig config = this.rosePlugin.getRoseConfig();
        if (config.get(SettingKey.MYSQL_SETTINGS_ENABLED)) {
            this.databaseConnector = new MySQLConnector(this.rosePlugin,
                config.get(SettingKey.MYSQL_SETTINGS_HOSTNAME), config.get(SettingKey.MYSQL_SETTINGS_PORT),
                config.get(SettingKey.MYSQL_SETTINGS_DATABASE), config.get(SettingKey.MYSQL_SETTINGS_USERNAME),
                config.get(SettingKey.MYSQL_SETTINGS_PASSWORD), config.get(SettingKey.MYSQL_SETTINGS_USE_SSL),
                config.get(SettingKey.MYSQL_SETTINGS_POOL_SIZE));
            ready = query(SoulsStore::validSchema, false);
        }
        if (!ready) {
            this.rosePlugin.getLogger().severe("ANDLINE · Проверьте подключение MySQL, InnoDB, уникальность users.uuid и права на users.souls.");
            Bukkit.getPluginManager().disablePlugin(this.rosePlugin);
            return;
        }
        this.rosePlugin.getLogger().info("ANDLINE · Форк PlayerPoints 3.3.0 · Общий баланс users.souls");
    }

    @Override
    public void disable() {
        ready = false;
        DatabaseConnector old = this.databaseConnector;
        this.databaseConnector = null;
        display.invalidateAll();
        recent.invalidateAll();
        if (old != null) {
            try { old.closeConnection(); }
            catch (RuntimeException ex) {
                this.rosePlugin.getLogger().warning("ANDLINE · Не удалось закрыть пул MySQL.");
            }
        }
    }

    @FunctionalInterface
    private interface Query<T> { T run(Connection db) throws SQLException; }

    private <T> T query(Query<T> task, T failure) {
        DatabaseConnector connector = this.databaseConnector;
        if (connector == null) return failure;
        AtomicReference<T> result = new AtomicReference<>(failure);
        try {
            connector.connect(db -> result.set(task.run(db)));
        } catch (RuntimeException ex) {
            this.rosePlugin.getLogger().warning("ANDLINE · Ошибка базы данных (" + ex.getClass().getSimpleName() + ")");
        }
        return result.get();
    }

    private <T> T run(Query<T> task, T failure) {
        return ready ? query(task, failure) : failure;
    }

    // Public entry points retained for plugins compiled against 3.3.0.
    @EventHandler
    public void onPlayerPreLogin(AsyncPlayerPreLoginEvent event) {
        if (event.getLoginResult() == AsyncPlayerPreLoginEvent.Result.ALLOWED)
            loadDisplay(event.getUniqueId());
    }

    private Integer loadDisplay(UUID uuid) {
        Integer value = balance(uuid);
        if (value != null) display.put(uuid, value);
        else display.invalidate(uuid);
        recent.put(uuid, true);
        return value;
    }

    public void onPlayerJoin(PlayerJoinEvent event) {}
    public void refreshPoints(UUID uuid) { recent.invalidate(uuid); }

    /** Preload on login. A cold read after a reload still returns a numeric placeholder. */
    public Integer displayBalance(UUID uuid) {
        if (!ready) return null;
        Integer last = display.getIfPresent(uuid);
        if (recent.getIfPresent(uuid) == null && loading.add(uuid)) {
            if (last == null) {
                try { return loadDisplay(uuid); }
                finally { loading.remove(uuid); }
            }
            this.rosePlugin.getScheduler().runTaskAsync(() -> {
                try {
                    loadDisplay(uuid);
                } finally {
                    loading.remove(uuid);
                }
            });
        }
        return last;
    }
    public void updateCachedUsernames(Map<UUID, String> cachedUsernames) {}

    public Integer balance(UUID playerId) {
        return run(db -> SoulsStore.read(db, playerId, false), null);
    }

    public int getEffectivePoints(UUID playerId) {
        Integer amount = balance(playerId);
        return amount == null ? 0 : amount;
    }

    public boolean setPoints(UUID playerId, int amount) {
        return setPointsIfUnchanged(playerId, amount, null);
    }

    public boolean setPointsIfUnchanged(UUID id, int value, Integer expected) {
        boolean changed = value >= 0 && run(db -> SoulsStore.modify(db, id, value, true, expected), false);
        if (changed) refreshPoints(id);
        return changed;
    }

    public boolean offsetPoints(UUID id, int delta) {
        boolean changed = run(db -> SoulsStore.modify(db, id, delta, false, null), false);
        if (changed) refreshPoints(id);
        return changed;
    }

    public boolean transfer(UUID sender, UUID recipient, int amount) {
        boolean changed = run(db -> SoulsStore.pay(db, sender, recipient, amount), false);
        if (changed) { refreshPoints(sender); refreshPoints(recipient); }
        return changed;
    }

    public boolean offsetAllPoints(int amount) {
        boolean changed = run(db -> SoulsStore.offsetAll(db, amount), false);
        if (changed) recent.invalidateAll();
        return changed;
    }

    public boolean doesDataExist() {
        return run(db -> {
            try (Statement st = db.createStatement();
                 ResultSet rs = st.executeQuery("SELECT uuid FROM users WHERE uuid IS NOT NULL LIMIT 1")) {
                return rs.next();
            }
        }, false);
    }

    public List<SortedPlayer> getTopSortedPoints(Integer limit) {
        return run(db -> {
            List<SortedPlayer> list = new ArrayList<>();
            String sql = "SELECT uuid,name,souls FROM users WHERE uuid IS NOT NULL ORDER BY souls DESC,uuid"
                + (limit == null ? "" : " LIMIT " + Math.max(0, limit));
            try (Statement st = db.createStatement(); ResultSet rs = st.executeQuery(sql)) {
                while (rs.next()) list.add(new SortedPlayer(UUID.fromString(rs.getString(1)),
                    rs.getString(2), SoulsStore.balance(rs, 3)));
            }
            return list;
        }, Collections.emptyList());
    }

    public Map<UUID, Long> getOnlineTopSortedPointPositions() {
        Set<UUID> online = Bukkit.getOnlinePlayers().stream().map(Player::getUniqueId).collect(Collectors.toSet());
        if (online.isEmpty()) return Collections.emptyMap();
        return run(db -> {
            Map<UUID, Long> positions = new HashMap<>();
            String sql = "SELECT uuid,ROW_NUMBER() OVER (ORDER BY souls DESC,uuid) FROM users WHERE uuid IS NOT NULL";
            try (Statement st = db.createStatement(); ResultSet rs = st.executeQuery(sql)) {
                while (rs.next()) {
                    UUID id = UUID.fromString(rs.getString(1));
                    if (online.contains(id)) positions.put(id, rs.getLong(2));
                }
            }
            return positions;
        }, Collections.emptyMap());
    }

    public String lookupCachedUsername(UUID uuid) {
        return run(db -> {
            try (PreparedStatement ps = db.prepareStatement("SELECT name FROM users WHERE uuid=?")) {
                ps.setString(1, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) { return rs.next() ? rs.getString(1) : null; }
            }
        }, null);
    }

    public Tuple<UUID, String> findPlayer(String name) {
        if (name == null || name.trim().isEmpty()) return null;
        return run(db -> {
            try (PreparedStatement ps = db.prepareStatement("SELECT uuid,name FROM users WHERE name=? LIMIT 2")) {
                ps.setString(1, name);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) return null;
                    String uuid = rs.getString(1), exact = rs.getString(2);
                    if (uuid == null || !name.equalsIgnoreCase(exact) || rs.next()) return null;
                    return new Tuple<>(UUID.fromString(uuid), exact);
                }
            }
        }, null);
    }

    public UUID lookupCachedUUID(String username) {
        Tuple<UUID, String> player = findPlayer(username);
        return player == null ? null : player.getFirst();
    }

    // A legacy import used to delete every wallet. Never run one against site accounts.
    public void importData(SortedSet<SortedPlayer> data, Map<UUID, String> cachedUsernames) {
        throw new UnsupportedOperationException("ANDLINE wallets cannot be replaced by an import");
    }

    public boolean importLegacyTable(String tableName) { return false; }

    @Override
    public List<Supplier<? extends DataMigration>> getDataMigrations() { return Collections.emptyList(); }
}
