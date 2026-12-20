package org.black_ixx.playerpoints.commands;

import dev.rosewood.rosegarden.command.argument.ArgumentHandlers;
import dev.rosewood.rosegarden.command.framework.ArgumentsDefinition;
import dev.rosewood.rosegarden.command.framework.CommandContext;
import dev.rosewood.rosegarden.command.framework.CommandInfo;
import dev.rosewood.rosegarden.command.framework.annotation.RoseExecutable;
import dev.rosewood.rosegarden.utils.StringPlaceholders;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.black_ixx.playerpoints.PlayerPoints;
import org.black_ixx.playerpoints.manager.DataManager;
import org.black_ixx.playerpoints.util.PointsUtils;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class GiveAllCommand extends BasePointsCommand {

    public GiveAllCommand(PlayerPoints playerPoints) {
        super(playerPoints);
    }

    @RoseExecutable
    public void execute(CommandContext context, Integer amount, String includeOffline, String silentFlag) {
        CommandSender sender = context.getSender();
        if (amount <= 0) {
            this.localeManager.sendCommandMessage(sender, "invalid-amount");
            return;
        }
        List<UUID> playerIds = Bukkit.getOnlinePlayers().stream().map(Player::getUniqueId).collect(Collectors.toList());
        this.rosePlugin.getScheduler().runTaskAsync(() -> {
            List<UUID> credited = new java.util.ArrayList<>();
            boolean complete;
            if (includeOffline != null) {
                complete = this.rosePlugin.getManager(DataManager.class).offsetAllPoints(amount);
                if (complete) credited.addAll(playerIds);
            } else {
                for (UUID id : playerIds)
                    if (this.api.give(id, amount)) credited.add(id);
                complete = credited.size() == playerIds.size();
            }
            this.rosePlugin.getScheduler().runTask(() -> {
                if (!complete) sender.sendMessage("§dANDLINE §8· §fНе все начисления прошли. Проверьте балансы перед повтором.");
                if (silentFlag != null) return;
                for (UUID id : credited) {
                    Player player = Bukkit.getPlayer(id);
                    if (player != null)
                        this.localeManager.sendCommandMessage(player, "command-give-received", StringPlaceholders.builder("amount", PointsUtils.formatPoints(amount))
                                .add("currency", this.localeManager.getCurrencyName(amount)).build());
                }
                if (complete)
                    this.localeManager.sendCommandMessage(sender, "command-giveall-success", StringPlaceholders.builder("amount", PointsUtils.formatPoints(amount))
                            .add("currency", this.localeManager.getCurrencyName(amount)).build());
            });
        });
    }

    @Override
    protected CommandInfo createCommandInfo() {
        return CommandInfo.builder("giveall")
                .descriptionKey("command-giveall-description")
                .permission("playerpoints.giveall")
                .arguments(ArgumentsDefinition.builder()
                        .required("amount", ArgumentHandlers.INTEGER)
                        .optional("*", ArgumentHandlers.forValues(String.class, "*"))
                        .optional("-s", ArgumentHandlers.forValues(String.class, "-s"))
                        .build())
                .build();
    }

}
