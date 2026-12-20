package org.black_ixx.playerpoints.commands;

import dev.rosewood.rosegarden.command.framework.BaseRoseCommand;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.black_ixx.playerpoints.PlayerPoints;
import org.bukkit.command.CommandSender;
import org.black_ixx.playerpoints.PlayerPointsAPI;
import org.black_ixx.playerpoints.manager.LocaleManager;

public abstract class BasePointsCommand extends BaseRoseCommand {

    protected final PlayerPointsAPI api;
    protected final LocaleManager localeManager;

    public BasePointsCommand(PlayerPoints playerPoints) {
        super(playerPoints);
        this.api = playerPoints.getAPI();
        this.localeManager = playerPoints.getManager(LocaleManager.class);
    }

    // Keep database calls out of the server tick. The public Java API stays synchronous.
    protected <T> void wallet(CommandSender sender, Supplier<T> action, Consumer<T> reply) {
        this.rosePlugin.getScheduler().runTaskAsync(() -> {
            T result = action.get();
            this.rosePlugin.getScheduler().runTask(() -> {
                if (result == null)
                    sender.sendMessage("§dANDLINE §8· §fБаланс сейчас недоступен. Попробуйте позже.");
                else
                    reply.accept(result);
            });
        });
    }

    protected Integer readBalance(java.util.UUID player) {
        return this.rosePlugin.getManager(org.black_ixx.playerpoints.manager.DataManager.class).balance(player);
    }
}
