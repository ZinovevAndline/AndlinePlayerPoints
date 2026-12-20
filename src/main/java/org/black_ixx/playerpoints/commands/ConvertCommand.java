package org.black_ixx.playerpoints.commands;

import dev.rosewood.rosegarden.command.argument.ArgumentHandlers;
import dev.rosewood.rosegarden.command.framework.ArgumentsDefinition;
import dev.rosewood.rosegarden.command.framework.CommandContext;
import dev.rosewood.rosegarden.command.framework.CommandInfo;
import dev.rosewood.rosegarden.command.framework.annotation.RoseExecutable;
import org.black_ixx.playerpoints.PlayerPoints;
import org.black_ixx.playerpoints.conversion.CurrencyPlugin;

public class ConvertCommand extends BasePointsCommand {

    public ConvertCommand(PlayerPoints playerPoints) {
        super(playerPoints);
    }

    @RoseExecutable
    public void execute(CommandContext context, CurrencyPlugin currencyPlugin, String confirm) {
        context.getSender().sendMessage("§dANDLINE §8· §fИмпорт отключён. Баланс душ хранится в аккаунте на сайте.");
    }

    @Override
    protected CommandInfo createCommandInfo() {
        return CommandInfo.builder("convert")
                .descriptionKey("command-convert-description")
                .permission("playerpoints.convert")
                .arguments(ArgumentsDefinition.builder()
                        .required("plugin", ArgumentHandlers.forEnum(CurrencyPlugin.class))
                        .optional("confirm", ArgumentHandlers.forValues(String.class, "confirm"))
                        .build())
                .build();
    }

}
