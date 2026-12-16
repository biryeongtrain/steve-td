package local.combat;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import kim.biryeong.semiontd.game.AssignedParticipant;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.SemionGame;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.tower.demonlord.DemonLordBinding;
import kim.biryeong.semiontd.tower.demonlord.DemonLordService;
import kim.biryeong.semiontd.tower.demonlord.DemonLordSkill;
import kim.biryeong.semiontd.tower.demonlord.DemonLordSkillShop;
import kim.biryeong.semiontd.tower.demonlord.DemonLordStates;
import kim.biryeong.semiontd.tower.income.IncomeTower;
import kim.biryeong.semiontd.tower.income.IncomeTowerService;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** Fresh loopback peers stand in for players. Only normal purchases and casts change the combat state. */
public final class Invasion {
    private static final Random ARCHER_SEEDS = new Random(263);
    private static int draws;

    public static long archerSeed() {
        draws++;
        return ARCHER_SEEDS.nextLong();
    }

    static int archerDraws() {
        return draws;
    }

    static final List<AssignedParticipant> PLAYERS = List.of(player("NetQA1", TeamId.RED), player("NetQA2", TeamId.BLUE));
    static final List<String> UNDEAD = List.of("t1_zombie_tower", "t1_skeleton_tower", "t1_zombie_tower",
            "t1_skeleton_tower", "t1_undead_animal_tower", "t1_skeleton_tower");
    private static final UUID LORD = PLAYERS.getLast().uuid();
    private static final List<DemonLordBinding> KEYS = List.of(DemonLordBinding.SLOT_1, DemonLordBinding.SLOT_2,
            DemonLordBinding.SLOT_3, DemonLordBinding.SLOT_4);
    private static final List<DemonLordSkill> SKILLS = List.of(DemonLordSkill.SOUL_DRAIN, DemonLordSkill.WAVE_OF_MALICE,
            DemonLordSkill.DEMON_BARRIER, DemonLordSkill.ROAR_OF_DREAD);

    private static AssignedParticipant player(String name, TeamId team) {
        UUID id = UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8));
        return new AssignedParticipant(id, name, team, 1);
    }

    static void seedPlayers(MinecraftServer server) {
        requirePlayers(server);
        for (var participant : PLAYERS) {
            server.getPlayerList().getPlayer(participant.uuid()).getRandom().setSeed(263L + participant.teamId().ordinal());
        }
    }

    static void stationaryInputs(MinecraftServer server) {
        // The peers acknowledge teleports but do not simulate client movement. Supply the same idle
        // motion at the start of each logical tick, independently of the TCP reader's wall clock.
        for (var participant : PLAYERS) {
            var player = server.getPlayerList().getPlayer(participant.uuid());
            if (player != null) {
                player.setKnownMovement(Vec3.ZERO);
                player.setDeltaMovement(Vec3.ZERO);
            }
        }
    }

    static void requirePlayers(MinecraftServer server) {
        for (var p : PLAYERS) {
            var player = server.getPlayerList().getPlayer(p.uuid());
            if (player == null || !player.connection.isAcceptingMessages()) {
                throw new IllegalStateException("Missing peer " + p.name());
            }
        }
    }

    static int targetId(Entity entity) {
        // Login packet timing determines vanilla player entity IDs. Encode their stable roster slots.
        if (entity instanceof ServerPlayer) {
            for (int i = 0; i < PLAYERS.size(); i++) {
                if (PLAYERS.get(i).uuid().equals(entity.getUUID())) return -2 - i;
            }
        }
        return entity.getId();
    }

    static void purchase(SemionGame game, PlayerLane lane, BlockPos base, List<MatchBattle.Action> actions) {
        var economy = game.players().get(LORD).economy();
        var state = DemonLordStates.get(LORD);
        if (state == null) throw new IllegalStateException("Missing demon lord");
        for (int i = 0; i < KEYS.size(); i++) {
            var binding = KEYS.get(i);
            if (state.loadout().slot(binding).isPresent()) continue;
            var result = DemonLordSkillShop.buy(state, economy, binding, SKILLS.get(i));
            actions.add(new MatchBattle.Action(game.currentTick(), TeamId.BLUE, "buy " + SKILLS.get(i), result.name()));
            if (result != DemonLordSkillShop.Result.SUCCESS) break;
        }
        for (var binding : KEYS) {
            var slot = state.loadout().slot(binding).orElse(null);
            if (slot == null || slot.maxTier()) continue;
            var result = DemonLordSkillShop.upgrade(state, economy, binding);
            actions.add(new MatchBattle.Action(game.currentTick(), TeamId.BLUE, "rank " + slot.skill(), result.name()));
            if (result != DemonLordSkillShop.Result.SUCCESS) break;
        }
        var position = base.offset(5, 0, 14);
        var grid = GridPosition.from(position);
        boolean build = lane.towerAt(grid) == null;
        var result = build ? IncomeTowerService.build(game, LORD, position, "goblin_scout")
                : IncomeTowerService.upgrade(game, LORD, grid);
        actions.add(new MatchBattle.Action(game.currentTick(), TeamId.BLUE, build ? "build goblin_scout" : "reinforce", result.name()));
    }

    static void cast(SemionGame game, MinecraftServer server, List<MatchBattle.Action> actions) {
        var state = DemonLordStates.get(LORD);
        if (state == null || !state.inCombat() || game.phaseTicks() < 30 || game.phaseTicks() % 10 != 0) return;
        var player = server.getPlayerList().getPlayer(LORD);
        PlayerLane lane = game.playerLane(LORD).orElseThrow();
        if (lane.activeMonsters().isEmpty()) return;
        long now = lane.arenaWorld().getGameTime();
        for (var binding : KEYS) {
            var slot = state.loadout().slot(binding).orElse(null);
            if (slot == null || !state.isSkillReady(slot.skill(), now)) continue;
            boolean cast = DemonLordService.tryCast(player, lane, state, binding, now);
            actions.add(new MatchBattle.Action(game.currentTick(), TeamId.BLUE, "cast " + slot.skill(), String.valueOf(cast)));
            return;
        }
    }

    record Lord(double x, double y, double z, boolean fighting, int level, double xp, double hp, double maxHp,
                double shield, double physical, double magic, int incomeLevel, List<List<?>> slots) {}

    static Lord snapshot(PlayerLane lane) {
        var state = DemonLordStates.get(LORD);
        if (state == null) return null;
        var player = lane.arenaWorld().getServer().getPlayerList().getPlayer(LORD);
        var slots = new ArrayList<List<?>>();
        long time = lane.arenaWorld().getGameTime();
        for (var key : KEYS) {
            state.loadout().slot(key).ifPresent(slot -> slots.add(List.of(key, slot.skill(), slot.tier(),
                    state.remainingCooldownTicks(slot.skill(), time))));
        }
        int income = lane.towers().stream().filter(IncomeTower.class::isInstance)
                .mapToInt(t -> ((IncomeTower) t).level()).sum();
        return new Lord(player.getX(), player.getY(), player.getZ(), state.inCombat(), state.level(),
                state.experience(), state.health(), state.maxHealth(), state.shield(), state.roundPhysicalDamageDealt(),
                state.roundMagicDamageDealt(), income, slots);
    }
}
