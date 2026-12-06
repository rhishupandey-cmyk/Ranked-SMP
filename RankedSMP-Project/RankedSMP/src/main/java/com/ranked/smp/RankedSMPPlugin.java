package com.ranked.smp;

import org.bukkit.plugin.java.JavaPlugin;

public class RankedSMPPlugin extends JavaPlugin {

    private GameManager gameManager;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        this.gameManager = new GameManager(this);
        this.gameManager.loadState();

        CommandHandler commandHandler = new CommandHandler(this.gameManager);
        if (getCommand("start") != null) {
            getCommand("start").setExecutor(commandHandler);
        }
        if (getCommand("rewind") != null) {
            getCommand("rewind").setExecutor(commandHandler);
        }
        if (getCommand("rank") != null) {
            getCommand("rank").setExecutor(commandHandler);
        }

        getServer().getPluginManager().registerEvents(new CombatListener(this.gameManager), this);
        getLogger().info("RankedSMP enabled.");
    }

    @Override
    public void onDisable() {
        if (this.gameManager != null) {
            this.gameManager.cancelTasks();
            this.gameManager.saveState();
        }
        getLogger().info("RankedSMP disabled.");
    }
}
