package com.ranked.smp;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.io.File;
import java.io.IOException;
import java.util.*;

public class GameManager {

    private static final long GRACE_PERIOD_SECONDS = 3600L;
    private static final double INITIAL_BORDER_SIZE = 15.0;
    private static final double FINAL_BORDER_SIZE = 50000.0;

    private final RankedSMPPlugin plugin;
    private final File stateFile;
    private final Map<UUID, Integer> playerRanks = new LinkedHashMap<>();
    private final Deque<Map<UUID, Integer>> rankHistory = new ArrayDeque<>();

    private boolean gameStarted = false;
    private boolean gracePeriodActive = false;
    private boolean ranksAssigned = false;
    private long graceEndEpochMillis = 0L;

    private BukkitTask countdownTask;
    private BukkitTask graceTask;

    public GameManager(RankedSMPPlugin plugin) {
        this.plugin = plugin;
        this.stateFile = new File(plugin.getDataFolder(), "state.yml");
    }

    public boolean isRanksAssigned() {
        return ranksAssigned;
    }

    public boolean isGracePeriodActive() {
        return gracePeriodActive;
    }

    public Integer getRank(UUID uuid) {
        return playerRanks.get(uuid);
    }

    public void startGame() {
        cancelTasks();
        rankHistory.clear();
        playerRanks.clear();
        ranksAssigned = false;
        gracePeriodActive = true;
        gameStarted = true;

        World overworld = getPrimaryWorld();
        if (overworld != null) {
            WorldBorder border = overworld.getWorldBorder();
            border.setCenter(0.0, 0.0);
            border.setSize(INITIAL_BORDER_SIZE);
        }

        clearAllVisualRanks();
        saveState();

        final int[] count = {3};
        countdownTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (count[0] > 0) {
                Component msg = Component.text("Bound SMP S2 start in ", NamedTextColor.GOLD)
                        .append(Component.text(String.valueOf(count[0]), NamedTextColor.YELLOW, TextDecoration.BOLD));
                Bukkit.getServer().sendMessage(msg);
                playSoundAll(Sound.BLOCK_NOTE_BLOCK_PLING);
                count[0]--;
            } else {
                Component goMsg = Component.text("Bound SMP S2 start in ", NamedTextColor.GOLD)
                        .append(Component.text("GO!", NamedTextColor.GREEN, TextDecoration.BOLD));
                Bukkit.getServer().sendMessage(goMsg);
                playSoundAll(Sound.ENTITY_PLAYER_LEVELUP);

                if (countdownTask != null) {
                    countdownTask.cancel();
                    countdownTask = null;
                }

                beginGracePeriod();
            }
        }, 0L, 20L);
    }

    private void beginGracePeriod() {
        World overworld = getPrimaryWorld();
        if (overworld != null) {
            WorldBorder border = overworld.getWorldBorder();
            border.setSize(INITIAL_BORDER_SIZE);
            border.setSize(FINAL_BORDER_SIZE, GRACE_PERIOD_SECONDS);
        }

        graceEndEpochMillis = System.currentTimeMillis() + (GRACE_PERIOD_SECONDS * 1000L);
        gracePeriodActive = true;
        saveState();

        Bukkit.getServer().sendMessage(Component.text(
                "1-hour grace period started! World border expanding from 15x15 to 50000x50000.",
                NamedTextColor.AQUA
        ));

        graceTask = Bukkit.getScheduler().runTaskLater(plugin, this::assignRandomRanks, GRACE_PERIOD_SECONDS * 20L);
    }

    public void assignRandomRanks() {
        gracePeriodActive = false;
        ranksAssigned = true;
        playerRanks.clear();

        List<Player> players = new ArrayList<>(Bukkit.getOnlinePlayers());
        Collections.shuffle(players);

        int rank = 1;
        for (Player player : players) {
            playerRanks.put(player.getUniqueId(), rank);
            applyRankVisual(player, rank);
            player.sendMessage(Component.text("Grace period over! Your starting rank is ", NamedTextColor.GOLD)
                    .append(Component.text("[" + rank + "]", NamedTextColor.YELLOW, TextDecoration.BOLD)));
            rank++;
        }

        saveState();
        Bukkit.getServer().sendMessage(Component.text("All ranks have been assigned!", NamedTextColor.GREEN));
    }

    public void swapRanksOnKill(Player killer, Player victim) {
        if (!ranksAssigned || killer.getUniqueId().equals(victim.getUniqueId())) {
            return;
        }

        Integer killerRank = playerRanks.get(killer.getUniqueId());
        Integer victimRank = playerRanks.get(victim.getUniqueId());
        if (killerRank == null || victimRank == null) {
            return;
        }

        rankHistory.push(new LinkedHashMap<>(playerRanks));

        playerRanks.put(killer.getUniqueId(), victimRank);
        playerRanks.put(victim.getUniqueId(), killerRank);

        refreshAllVisuals();
        saveState();

        Bukkit.getServer().sendMessage(Component.text(killer.getName(), NamedTextColor.RED)
                .append(Component.text(" killed ", NamedTextColor.GRAY))
                .append(Component.text(victim.getName(), NamedTextColor.RED))
                .append(Component.text(" and swapped ranks! (", NamedTextColor.GOLD))
                .append(Component.text(killer.getName() + " [" + victimRank + "]", NamedTextColor.YELLOW))
                .append(Component.text(", ", NamedTextColor.GOLD))
                .append(Component.text(victim.getName() + " [" + killerRank + "]", NamedTextColor.YELLOW))
                .append(Component.text(")", NamedTextColor.GOLD)));
    }

    public String rewind(String mode) {
        if ("all".equalsIgnoreCase(mode)) {
            cancelTasks();
            rankHistory.clear();
            playerRanks.clear();
            gameStarted = false;
            gracePeriodActive = false;
            ranksAssigned = false;
            graceEndEpochMillis = 0L;

            World overworld = getPrimaryWorld();
            if (overworld != null) {
                overworld.getWorldBorder().reset();
            }

            clearAllVisualRanks();
            saveState();
            return "Rewound full game state and reset the world border.";
        }

        if (!rankHistory.isEmpty()) {
            Map<UUID, Integer> previous = rankHistory.pop();
            playerRanks.clear();
            playerRanks.putAll(previous);
            ranksAssigned = true;
            refreshAllVisuals();
            saveState();
            return "Rewound to the previous rank state.";
        }

        if (ranksAssigned) {
            ranksAssigned = false;
            gracePeriodActive = true;
            graceEndEpochMillis = System.currentTimeMillis() + (GRACE_PERIOD_SECONDS * 1000L);
            clearAllVisualRanks();
            saveState();
            return "Rewound rank assignment back to grace period.";
        }

        return "Nothing to rewind.";
    }

    public void applyRankVisual(Player player, int rank) {
        Component suffix = Component.text("[" + rank + "]", NamedTextColor.GOLD);
        player.playerListName(Component.text(player.getName(), NamedTextColor.WHITE).append(suffix));

        Scoreboard board = Bukkit.getScoreboardManager().getMainScoreboard();
        String teamName = "rsmp_" + player.getName().substring(0, Math.min(player.getName().length(), 11));
        Team team = board.getTeam(teamName);
        if (team == null) {
            team = board.registerNewTeam(teamName);
        }
        team.suffix(suffix);
        if (!team.hasEntry(player.getName())) {
            team.addEntry(player.getName());
        }
    }

    public void refreshAllVisuals() {
        for (Player online : Bukkit.getOnlinePlayers()) {
            Integer rank = playerRanks.get(online.getUniqueId());
            if (rank != null) {
                applyRankVisual(online, rank);
            }
        }
    }

    public void clearAllVisualRanks() {
        for (Player online : Bukkit.getOnlinePlayers()) {
            online.playerListName(Component.text(online.getName(), NamedTextColor.WHITE));
        }
        Scoreboard board = Bukkit.getScoreboardManager().getMainScoreboard();
        for (Team team : new ArrayList<>(board.getTeams())) {
            if (team.getName().startsWith("rsmp_")) {
                team.unregister();
            }
        }
    }

    public void cancelTasks() {
        if (countdownTask != null) {
            countdownTask.cancel();
            countdownTask = null;
        }
        if (graceTask != null) {
            graceTask.cancel();
            graceTask = null;
        }
    }

    public void saveState() {
        if (!plugin.getDataFolder().exists() && !plugin.getDataFolder().mkdirs()) {
            return;
        }
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("gameStarted", gameStarted);
        yaml.set("gracePeriodActive", gracePeriodActive);
        yaml.set("ranksAssigned", ranksAssigned);
        yaml.set("graceEndEpochMillis", graceEndEpochMillis);

        Map<String, Integer> serializedRanks = new LinkedHashMap<>();
        for (Map.Entry<UUID, Integer> entry : playerRanks.entrySet()) {
            serializedRanks.put(entry.getKey().toString(), entry.getValue());
        }
        yaml.set("ranks", serializedRanks);

        try {
            yaml.save(stateFile);
        } catch (IOException e) {
            plugin.getLogger().warning("Failed to save state.yml: " + e.getMessage());
        }
    }

    public void loadState() {
        if (!stateFile.exists()) {
            return;
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(stateFile);
        gameStarted = yaml.getBoolean("gameStarted", false);
        gracePeriodActive = yaml.getBoolean("gracePeriodActive", false);
        ranksAssigned = yaml.getBoolean("ranksAssigned", false);
        graceEndEpochMillis = yaml.getLong("graceEndEpochMillis", 0L);

        if (yaml.isConfigurationSection("ranks")) {
            for (String key : yaml.getConfigurationSection("ranks").getKeys(false)) {
                try {
                    UUID uuid = UUID.fromString(key);
                    playerRanks.put(uuid, yaml.getInt("ranks." + key));
                } catch (IllegalArgumentException ignored) {
                }
            }
        }

        if (gracePeriodActive && !ranksAssigned) {
            long remainingMillis = graceEndEpochMillis - System.currentTimeMillis();
            if (remainingMillis <= 0L) {
                assignRandomRanks();
            } else {
                long remainingTicks = Math.max(1L, remainingMillis / 50L);
                graceTask = Bukkit.getScheduler().runTaskLater(plugin, this::assignRandomRanks, remainingTicks);
            }
        } else if (ranksAssigned) {
            refreshAllVisuals();
        }
    }

    private World getPrimaryWorld() {
        return Bukkit.getWorlds().isEmpty() ? null : Bukkit.getWorlds().get(0);
    }

    private void playSoundAll(Sound sound) {
        for (Player player : Bukkit.getOnlinePlayers()) {
            player.playSound(player.getLocation(), sound, 1.0f, 1.0f);
        }
    }
}
