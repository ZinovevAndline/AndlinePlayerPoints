package org.black_ixx.playerpoints.manager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;

/** ANDLINE wallet. No cached balances or pending write-behind transactions. */
final class SoulsStore {
    private SoulsStore() {}

    static boolean validSchema(Connection db) throws SQLException {
        String sql = "SELECT 1 FROM information_schema.tables t WHERE t.table_schema=DATABASE() "
            + "AND t.table_name='users' AND t.engine='InnoDB' AND EXISTS ("
            + "SELECT 1 FROM information_schema.statistics WHERE table_schema=DATABASE() "
            + "AND table_name='users' AND non_unique=0 GROUP BY index_name "
            + "HAVING COUNT(*)=1 AND MAX(column_name)='uuid' AND MAX(sub_part) IS NULL)";
        try (Statement st = db.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            if (!rs.next()) return false;
        }
        try (Statement st = db.createStatement()) {
            st.executeQuery("SELECT uuid,name,souls FROM users LIMIT 0").close();
            // Check column-level UPDATE privileges without writing a single row.
            st.executeUpdate("UPDATE users SET souls=souls WHERE 1=0");
        }
        return true;
    }

    static int balance(ResultSet rs, int index) throws SQLException {
        long value = rs.getLong(index);
        if (rs.wasNull() || value < 0 || value > Integer.MAX_VALUE)
            throw new SQLException("Balance outside PlayerPoints integer range");
        return (int) value;
    }

    static Integer read(Connection db, UUID id, boolean lock) throws SQLException {
        String sql = "SELECT souls FROM users WHERE uuid=?" + (lock ? " FOR UPDATE" : "");
        try (PreparedStatement ps = db.prepareStatement(sql)) {
            ps.setString(1, id.toString());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? balance(rs, 1) : null;
            }
        }
    }

    private static boolean write(Connection db, UUID id, int before, long after) throws SQLException {
        if (after < 0 || after > Integer.MAX_VALUE) return false;
        if (before == after) return true;
        try (PreparedStatement ps = db.prepareStatement("UPDATE users SET souls=? WHERE uuid=? AND souls=?")) {
            ps.setLong(1, after);
            ps.setString(2, id.toString());
            ps.setInt(3, before);
            return ps.executeUpdate() == 1;
        }
    }

    private interface Change { boolean apply() throws SQLException; }

    private static boolean transaction(Connection db, Change change) throws SQLException {
        if (!db.getAutoCommit()) throw new SQLException("Expected a fresh connection");
        db.setAutoCommit(false);
        try {
            boolean ok = change.apply();
            if (ok) db.commit();
            else db.rollback();
            return ok;
        } catch (SQLException | RuntimeException e) {
            try { db.rollback(); }
            catch (SQLException rollback) {
                e.addSuppressed(rollback);
                // Never restore autocommit on a connection with an unresolved transaction.
                db.close();
            }
            throw e;
        } finally {
            if (!db.isClosed()) db.setAutoCommit(true);
        }
    }

    static boolean modify(Connection db, UUID id, int value, boolean absolute, Integer expected) throws SQLException {
        return transaction(db, () -> {
            Integer before = read(db, id, true);
            return before != null && (expected == null || expected.equals(before))
                && write(db, id, before, absolute ? value : (long) before + value);
        });
    }

    static boolean pay(Connection db, UUID sender, UUID recipient, int amount) throws SQLException {
        if (sender.equals(recipient) || amount <= 0) return false;
        return transaction(db, () -> {
            // Lock in the same order even for simultaneous transfers in opposite directions.
            boolean forward = sender.compareTo(recipient) < 0;
            Integer first = read(db, forward ? sender : recipient, true);
            Integer second = read(db, forward ? recipient : sender, true);
            if (first == null || second == null) return false;
            int from = forward ? first : second;
            int to = forward ? second : first;
            return from >= amount && to <= Integer.MAX_VALUE - amount
                && write(db, sender, from, from - amount)
                && write(db, recipient, to, to + amount);
        });
    }

    static boolean offsetAll(Connection db, int delta) throws SQLException {
        return transaction(db, () -> {
            try (Statement st = db.createStatement();
                 ResultSet rs = st.executeQuery("SELECT souls FROM users WHERE uuid IS NOT NULL FOR UPDATE")) {
                while (rs.next()) {
                    long next = (long) balance(rs, 1) + delta;
                    if (next < 0 || next > Integer.MAX_VALUE) return false;
                }
            }
            try (PreparedStatement ps = db.prepareStatement(
                    "UPDATE users SET souls=CAST(souls AS SIGNED)+? WHERE uuid IS NOT NULL")) {
                ps.setInt(1, delta);
                ps.executeUpdate();
            }
            return true;
        });
    }
}
