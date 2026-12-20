package org.black_ixx.playerpoints.commands;

import dev.rosewood.rosegarden.command.argument.ArgumentHandlers;
import dev.rosewood.rosegarden.command.framework.ArgumentsDefinition;
import dev.rosewood.rosegarden.command.framework.CommandContext;
import dev.rosewood.rosegarden.command.framework.CommandInfo;
import dev.rosewood.rosegarden.command.framework.annotation.RoseExecutable;
import org.black_ixx.playerpoints.PlayerPoints;

public class ImportCommand extends BasePointsCommand {

    public ImportCommand(PlayerPoints playerPoints) {
        super(playerPoints);
    }

    @RoseExecutable
    public void execute(CommandContext context, String confirm) {
        context.getSender().sendMessage("§dANDLINE §8· §fИмпорт отключён. Баланс душ хранится в аккаунте на сайте.");
    }

    @Override
    protected CommandInfo createCommandInfo() {
        return CommandInfo.builder("import")
                .descriptionKey("command-import-description")
                .permission("playerpoints.import")
                .arguments(ArgumentsDefinition.builder()
                        .optional("confirm", ArgumentHandlers.forValues(String.class, "confirm"))
                        .build())
                .build();
    }

}
