package com.ranked.smp;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

public class CommandHandler implements CommandExecutor {

    private final GameManager gameManager;

    public CommandHandler(GameManager gameManager) {
        this.gameManager = gameManager;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        String name = command.getName().toLowerCase();

        switch (name) {
            case "start" -> {
                if (!sender.isOp() && !sender.hasPermission("rankedsmp.admin")) {
                    sender.sendMessage(Component.text("Only operators can use /start.", NamedTextColor.RED));
                    return true;
                }
                gameManager.startGame();
                return true;
            }
            case "rewind" -> {
                if (!sender.isOp() && !sender.hasPermission("rankedsmp.admin")) {
                    sender.sendMessage(Component.text("Only operators can use /rewind.", NamedTextColor.RED));
                    return true;
                }
                String mode = args.length > 0 ? args[0] : "rank";
                String result = gameManager.rewind(mode);
                sender.sendMessage(Component.text(result, NamedTextColor.YELLOW));
                return true;
            }
            case "rank" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(Component.text("Only players can check their rank.", NamedTextColor.RED));
                    return true;
                }
                if (!gameManager.isRanksAssigned()) {
                    String status = gameManager.isGracePeriodActive()
                            ? "Ranks have not been assigned yet. The 1-hour grace period is still active."
                            : "Ranks have not been assigned yet.";
                    player.sendMessage(Component.text(status, NamedTextColor.GRAY));
                    return true;
                }
                Integer rank = gameManager.getRank(player.getUniqueId());
                if (rank == null) {
                    player.sendMessage(Component.text("You do not have a rank assigned yet.", NamedTextColor.GRAY));
                } else {
                    player.sendMessage(Component.text("Your current rank: ", NamedTextColor.GOLD)
                            .append(Component.text("[" + rank + "]", NamedTextColor.YELLOW, TextDecoration.BOLD)));
                }
                return true;
            }
            default -> {
                return false;
            }
        }
    }
}
