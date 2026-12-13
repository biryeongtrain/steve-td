package kim.biryeong.semiontd.game;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerScoreboard;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.PlayerTeam;

public final class VanillaTeamBridge {
    private static final String TEAM_PREFIX = "semion_";
    private static final String SPECTATOR_TEAM = "semion_spectator";

    private VanillaTeamBridge() {
    }

    public static void ensureTeams(MinecraftServer server) {
        for (TeamId teamId : TeamId.values()) {
            getOrCreateTeam(server.getScoreboard(), teamId);
        }
        getOrCreateSpectatorTeam(server.getScoreboard());
    }

    public static void assignPlayer(MinecraftServer server, ServerPlayer player, TeamId teamId) {
        ServerScoreboard scoreboard = server.getScoreboard();
        PlayerTeam team = getOrCreateTeam(scoreboard, teamId);
        String playerName = player.getGameProfile().name();
        scoreboard.removePlayerFromTeam(playerName);
        scoreboard.addPlayerToTeam(playerName, team);
    }

    public static void assignSpectator(MinecraftServer server, ServerPlayer player) {
        ServerScoreboard scoreboard = server.getScoreboard();
        PlayerTeam team = getOrCreateSpectatorTeam(scoreboard);
        String playerName = player.getGameProfile().name();
        scoreboard.removePlayerFromTeam(playerName);
        scoreboard.addPlayerToTeam(playerName, team);
    }

    private static PlayerTeam getOrCreateTeam(ServerScoreboard scoreboard, TeamId teamId) {
        String teamName = scoreboardTeamName(teamId);
        PlayerTeam team = scoreboard.getPlayerTeam(teamName);
        if (team == null) {
            team = scoreboard.addPlayerTeam(teamName);
        }

        team.setDisplayName(Component.literal("Semion " + teamId.name()));
        team.setColor(java.util.Optional.of(net.minecraft.world.scores.TeamColor.valueOf(color(teamId).name())));
        team.setAllowFriendlyFire(false);
        team.setSeeFriendlyInvisibles(true);
        return team;
    }

    private static PlayerTeam getOrCreateSpectatorTeam(ServerScoreboard scoreboard) {
        PlayerTeam team = scoreboard.getPlayerTeam(SPECTATOR_TEAM);
        if (team == null) {
            team = scoreboard.addPlayerTeam(SPECTATOR_TEAM);
        }

        team.setDisplayName(Component.literal("Semion Spectator"));
        team.setColor(java.util.Optional.of(net.minecraft.world.scores.TeamColor.valueOf(ChatFormatting.GRAY.name())));
        team.setAllowFriendlyFire(false);
        team.setSeeFriendlyInvisibles(true);
        return team;
    }

    private static String scoreboardTeamName(TeamId teamId) {
        return TEAM_PREFIX + teamId.name().toLowerCase();
    }

    private static ChatFormatting color(TeamId teamId) {
        return switch (teamId) {
            case RED -> ChatFormatting.RED;
            case BLUE -> ChatFormatting.BLUE;
            case GREEN -> ChatFormatting.GREEN;
            case YELLOW -> ChatFormatting.YELLOW;
            case PURPLE -> ChatFormatting.LIGHT_PURPLE;
            case AQUA -> ChatFormatting.AQUA;
        };
    }
}
