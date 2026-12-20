package org.black_ixx.playerpoints.util;

import java.util.UUID;
import org.black_ixx.playerpoints.PlayerPoints;
import org.black_ixx.playerpoints.manager.DataManager;

public final class NameFetcher {
    public static String getName(UUID uuid) {
        String name = PlayerPoints.getInstance().getManager(DataManager.class).lookupCachedUsername(uuid);
        return name != null ? name : "Unknown";
    }
}
