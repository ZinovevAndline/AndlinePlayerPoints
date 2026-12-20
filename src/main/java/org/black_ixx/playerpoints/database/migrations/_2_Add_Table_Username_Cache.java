package org.black_ixx.playerpoints.database.migrations;

import dev.rosewood.rosegarden.database.DataMigration;
import dev.rosewood.rosegarden.database.DatabaseConnector;
import java.sql.Connection;
import java.sql.SQLException;

public class _2_Add_Table_Username_Cache extends DataMigration {

    public _2_Add_Table_Username_Cache() {
        super(2);
    }

    @Override
    public void migrate(DatabaseConnector connector, Connection connection, String tablePrefix) throws SQLException {
        // The ANDLINE site owns its schema. Kept only for binary compatibility.
    }
}
