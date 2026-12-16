package kim.biryeong.semiontd.tower.animal;

import kim.biryeong.semiontd.combat.CombatRule;
import kim.biryeong.semiontd.combat.CombatRuntime;
import kim.biryeong.semiontd.combat.LaneBatch;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.function.Predicate;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.List;
import kim.biryeong.semiontd.tower.adv.AdvTowers;
import kim.biryeong.semiontd.tower.description.TowerDescriptionTemplate;
import kim.biryeong.semiontd.augment.AugmentCombat;
import kim.biryeong.semiontd.api.area.AreaVfxSpec;
import kim.biryeong.semiontd.api.area.AreaVfxStyles;
import kim.biryeong.semiontd.api.area.MonsterAreaEffectRequest;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.tower.EntityBackedTower;
import kim.biryeong.semiontd.tower.Tower;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.TowerUpgradeOption;
import kim.biryeong.semiontd.tower.TowerDataKey;
import kim.biryeong.semiontd.tower.area.AreaEffectIds;
import kim.biryeong.semiontd.tower.area.TowerAreaDamage;
import net.minecraft.resources.Identifier;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.phys.Vec3;

abstract class AnimalStackTower extends EntityBackedTower {
    static final String FRIENDSHIP = "job_animal_towers_s";
    static final String LEADER = "job_animal_towers_g1";
    static final String PACK = "job_animal_towers_g2";
    static final String UNION = "job_animal_towers_p";
    private static final TowerDataKey<Integer> PACK_HITS = TowerDataKey.of(
            Identifier.fromNamespaceAndPath("semiontd", "animal_pack_hits"), Integer.class);
    private int currentStacks;
    private int realStacks;
    // A snapshot of original allies makes sales, copies and repeated death notifications harmless.
    private Set<UUID> survivingPack;
    private int startingPackSize;
    private boolean lastSurvivor;
    private boolean leaderAuraActive;
    private boolean livingLeaderExists;
    private List<String> unionLeaders = List.of();

    protected AnimalStackTower(TowerType type, UUID ownerPlayer, TeamId teamId, int laneId, GridPosition position) {
        super(type, ownerPlayer, teamId, laneId, position);
    }

    protected AnimalStackTower(
            TowerType type,
            UUID ownerPlayer,
            TeamId teamId,
            int laneId,
            GridPosition originalPosition,
            GridPosition currentPosition
    ) {
        super(type, ownerPlayer, teamId, laneId, originalPosition, currentPosition);
    }

    @Override
    public void onPlaced(PlayerLane lane) {
        super.onPlaced(lane);
        refreshAnimalStacks(lane);
    }

    @Override
    public void onRemoved(PlayerLane lane) {
        super.onRemoved(lane);
        refreshAnimalStacks(lane);
    }

    @Override
    public void tick(PlayerLane lane) {
        if (!advanced()) refreshAnimalStacks(lane);
        super.tick(lane);
    }

    protected final int currentStacks() {
        return currentStacks;
    }

    protected final boolean advanced() {
        return AdvTowers.belongsTo(type(), AdvTowers.Family.ANIMAL);
    }

    protected final TowerType variant(TowerType role) {
        return advanced() ? AdvTowers.forRole(role) : role;
    }

    private boolean fullStackSurvivor() {
        return lastSurvivor && AdvTowers.find(type()).tier() >= 3 && atMaxStacks();
    }

    private double survivorStatMultiplier() {
        return fullStackSurvivor()
                ? TowerBalanceRuntime.ability("adv_animal_global", "fullStackSurvivorMultiplier") : 1.0;
    }

    // The final stat multiplier replaces the stack bonus. Never apply both to the same stacks.
    protected final int powerStacks() {
        if (CombatRuntime.enabled()) {
            boolean full = fullStackSurvivor();
            return (int) CombatRuntime.decide(CombatRule.PACK_POWER,
                    () -> lastSurvivor && !full ? currentStacks * 2 : currentStacks,
                    currentStacks, lastSurvivor ? 1 : 0, full ? 1 : 0);
        }
        return lastSurvivor && !fullStackSurvivor() ? currentStacks * 2 : currentStacks;
    }

    private int stackLimit() {
        return advanced() ? Math.min(AdvTowers.find(type()).tier(), maxStacks()) : maxStacks();
    }

    protected final boolean atMaxStacks() {
        return currentStacks >= stackLimit();
    }

    protected final boolean hasLeaderAura() {
        return leaderAuraActive;
    }

    protected final boolean isLeader() {
        return type().id().equals(leaderType().id());
    }

    protected final double leaderValue(String key) {
        return TowerBalanceRuntime.ability(leaderType().id(), key);
    }

    protected final double auraValue(TowerType leader, String key) {
        if (advanced()) {
            return leaderAuraActive && type().id().equals(variant(leader).id()) ? leaderValue(key) : 0.0;
        }
        if (unionLeaders.contains(leader.id())) {
            return TowerBalanceRuntime.ability(leader.id(), key)
                    * augmentSnapshot().parameter(UNION, "auraMultiplier", 2.0);
        }
        return unionLeaders.isEmpty() && hasLeaderAura() && leaderType().id().equals(leader.id())
                ? TowerBalanceRuntime.ability(leader.id(), key) : 0.0;
    }

    protected final double animalHealthMultiplier() {
        double bonus = auraValue(AnimalTowers.T4_PIG_LEADER_TOWER, "leaderMaxHealthBonus");
        if (!advanced() && isLeader() && augmentSnapshot().has(LEADER)) {
            bonus += augmentSnapshot().parameter(LEADER, "maxHealthBonus", 1.0);
        }
        return (1.0 + bonus) * survivorStatMultiplier();
    }

    @Override
    protected double builderCurrentMaxHealth() {
        return super.builderCurrentMaxHealth() * animalHealthMultiplier();
    }

    @Override
    public double modifyAttackDamage(SemionTowerEntity entity, SemionMonsterEntity target, double damage) {
        double bonus = auraValue(AnimalTowers.T4_RABBIT_LEADER_TOWER, "leaderDamageBonus");
        if (!advanced() && isLeader() && augmentSnapshot().has(LEADER)) {
            bonus += augmentSnapshot().parameter(LEADER, "damageBonus", .60);
        }
        if (!(this instanceof FoxTower) && target != null && target.getMaxHealth() > 0
                && target.getHealth() / target.getMaxHealth()
                <= auraValue(AnimalTowers.T4_FOX_LEADER_TOWER, "leaderExecuteThresholdBonus")) {
            bonus += auraValue(AnimalTowers.T4_FOX_LEADER_TOWER, "leaderExecuteDamageBonus");
        }
        if (CombatRuntime.enabled()) {
            double additive = bonus;
            double multiplier = survivorStatMultiplier();
            return CombatRuntime.decide(CombatRule.ANIMAL_ATTACK,
                    () -> damage * (1.0 + additive) * multiplier, damage, additive, multiplier);
        }
        return damage * (1.0 + bonus) * survivorStatMultiplier();
    }

    @Override
    public double modifyIncomingDamage(SemionTowerEntity entity, DamageSource source, double damage) {
        return damage * (1.0 - Math.min(.95,
                auraValue(AnimalTowers.T4_PIG_LEADER_TOWER, "leaderDamageReductionBonus")));
    }

    @Override
    public int adjustAttackInterval(int interval) {
        return Math.max(1, interval - (int) Math.round(
                auraValue(AnimalTowers.T4_WOLF_LEADER_TOWER, "leaderAttackIntervalReductionTicks")));
    }

    @Override
    public double adjustAttackRange(double range) {
        return range + auraValue(AnimalTowers.T4_RABBIT_LEADER_TOWER, "leaderRangeBonus");
    }

    @Override
    public void onWaveStarted(PlayerLane lane, int round) {
        super.onWaveStarted(lane, round);
        setData(PACK_HITS, 0);
        if (!advanced() || isTemporaryCopy() || survivingPack != null) return;
        survivingPack = new HashSet<>();
        for (Tower other : lane.towers()) {
            if (other != this && !other.isTemporaryCopy() && laneId() == other.laneId()
                    && ownerPlayer().equals(other.ownerPlayer())
                    && isStackFamily(other)) {
                survivingPack.add(other.logicalId());
            }
        }
        startingPackSize = survivingPack.size() + 1;
    }

    @Override
    public void onNearbyTowerDeath(PlayerLane lane, Tower other) {
        if (survivingPack == null || other == null || other.isTemporaryCopy()
                || !survivingPack.remove(other.logicalId()) || health() <= 0 || isDestroyed(lane)) return;
        double previousMax = currentMaxHealth();
        int limit = stackLimit();
        currentStacks = CombatRuntime.enabled()
                ? (int) CombatRuntime.decide(CombatRule.PACK_LOSS, () -> Math.min(limit, startingPackSize - 1 - survivingPack.size()),
                        startingPackSize, survivingPack.size(), limit)
                : Math.min(limit, startingPackSize - 1 - survivingPack.size());
        lastSurvivor = survivingPack.isEmpty();
        leaderAuraActive = isLeader() && lastSurvivor && atMaxStacks();
        // The final death may raise max health even if the stack count did not change.
        double gainedHealth = Math.max(0, currentMaxHealth() - previousMax);
        syncHealth(health() + gainedHealth);
        runtimeEntity(lane).ifPresent(entity -> entity.syncTowerState(this));
    }

    @Override
    public void resetForRound(PlayerLane lane) {
        setData(PACK_HITS, 0);
        if (advanced()) {
            survivingPack = null;
            lastSurvivor = false;
            leaderAuraActive = false;
            currentStacks = 0;
        }
        super.resetForRound(lane);
    }

    @Override
    public void onAttackResolved(SemionTowerEntity entity, SemionMonsterEntity target, double attempted,
                                 double outgoing, double dealt, boolean killed) {
        super.onAttackResolved(entity, target, attempted, outgoing, dealt, killed);
        if (advanced() || !AugmentCombat.allowsTriggers() || dealt <= 0.0 || entity == null || target == null) return;
        if (!advanced() && isLeader() && augmentSnapshot().has(LEADER)) {
            var request = new MonsterAreaEffectRequest(AreaEffectIds.tower(this, "augment_leader_splash"),
                    entity, target.position(), augmentSnapshot().parameter(LEADER, "radius", 2.5),
                    java.util.Set.of(), null, AreaVfxSpec.onTrigger(AreaVfxStyles.SPLASH));
            AugmentCombat.runWithoutTriggers(() -> TowerAreaDamage.apply(this, entity, request,
                    other -> attempted * augmentSnapshot().parameter(LEADER, "damageRatio", .60), true));
        }
        PlayerLane lane = attachedLane();
        if (!augmentSnapshot().has(PACK) || lane == null) return;
        List<AnimalStackTower> family = lane.towers().stream()
                .filter(AnimalStackTower.class::isInstance).map(AnimalStackTower.class::cast)
                .filter(other -> ownerPlayer().equals(other.ownerPlayer()) && isStackFamily(other)).toList();
        if (family.isEmpty()) return;
        AnimalStackTower counter = family.getFirst();
        int hits = counter.getDataOrDefault(PACK_HITS, 0) + 1;
        int every = Math.max(1, (int) augmentSnapshot().parameter(PACK, "everyAttacks", 5));
        counter.setData(PACK_HITS, hits % every);
        if (hits < every || !target.isAlive()) return;
        int remaining = (int) augmentSnapshot().parameter(PACK, "maxAllies", 3);
        for (AnimalStackTower other : family) {
            if (remaining <= 0) break;
            if (other == this || other.health() <= 0 || other.entityId().isEmpty()) continue;
            if (!(lane.arenaWorld().getEntity(other.entityId().getAsInt()) instanceof SemionTowerEntity ally)
                    || !ally.isAlive() || !ally.isValidAttackTarget(target)
                    || ally.distanceToSqr(target) > ally.attackRange() * ally.attackRange()
                    || kim.biryeong.semiontd.tower.succubus.SuccubusDreams.isAsleep(ally)) continue;
            AugmentCombat.additionalAttack(ally, target, augmentSnapshot().parameter(PACK, "damageRatio", 1.0));
            remaining--;
        }
    }

    @Override
    public final boolean meetsUpgradeRequirements(PlayerLane lane, TowerUpgradeOption option) {
        if (option == null || !option.targetType().id().equals(leaderType().id())) {
            return true;
        }
        return type().id().equals(leaderBaseType().id()) && realStacks >= maxStacks() && !hasOtherLivingLeader(lane);
    }

    @Override
    public java.util.List<String> runtimeDetailLines() {
        java.util.ArrayList<String> lines = new java.util.ArrayList<>();
        lines.add("무리 스택 " + currentStacks + "/" + stackLimit());
        if (survivingPack != null) {
            lines.add("같은 종류의 동물 " + (survivingPack.size() + (health() > 0 ? 1 : 0)) + "/" + startingPackSize + "마리 생존");
            if (lastSurvivor) {
                lines.add(fullStackSurvivor()
                        ? "마지막 한 마리 · 공격력·최대 체력 ×" + TowerDescriptionTemplate.formatNumber(survivorStatMultiplier())
                        : "마지막 한 마리 · 스택 보너스 ×2");
            }
        }
        if (!advanced() && realStacks < currentStacks) lines.add("종을 뛰어넘는 우정 +1 (승급 조건 제외)");
        if (!unionLeaders.isEmpty()) lines.add("우두머리 연합: " + unionLeaders.size() + "종 오라 공유");
        if (augmentSnapshot().has(PACK) && attachedLane() != null) {
            Tower counter = attachedLane().towers().stream()
                    .filter(other -> ownerPlayer().equals(other.ownerPlayer()) && isStackFamily(other))
                    .findFirst().orElse(this);
            lines.add("무리 공격 충전 " + counter.getDataOrDefault(PACK_HITS, 0) + "/"
                    + (int) augmentSnapshot().parameter(PACK, "everyAttacks", 5));
        }
        if (type().id().equals(leaderBaseType().id())) {
            lines.add("우두머리 승급: 최대 무리 " + (realStacks >= maxStacks() ? "충족" : "미충족")
                    + ", 계열 우두머리 " + (livingLeaderExists ? "존재" : "없음"));
        }
        if (isLeader()) {
            lines.add("우두머리 오라 " + (health() > 0.0 && atMaxStacks() && (!advanced() || lastSurvivor) ? "활성" : "비활성"));
        } else if (leaderAuraActive) {
            lines.add("우두머리 오라 적용 중");
        }
        return lines;
    }

    protected final int refreshStacks(PlayerLane lane) {
        if (advanced()) {
            if (survivingPack == null) {
                realStacks = (int) lane.towers().stream()
                        .filter(other -> other != this && !other.isTemporaryCopy() && laneId() == other.laneId())
                        .filter(other -> ownerPlayer().equals(other.ownerPlayer()) && isStackFamily(other))
                        .count();
                livingLeaderExists = hasOtherLivingLeader(lane);
            }
            return currentStacks;
        }
        applyCounts(lane, counts(lane));
        return currentStacks;
    }

    protected void onStacksChanged(PlayerLane lane, int previousStacks, int currentStacks) {
    }

    protected void onLeaderAuraChanged(PlayerLane lane, boolean previousActive, boolean currentActive) {
    }

    protected abstract boolean isStackFamily(Tower tower);

    protected abstract int maxStacks();

    protected abstract TowerType leaderBaseType();

    protected abstract TowerType leaderType();

    private record Counts(int real, int effective) {}

    private record Leaders(boolean other, boolean aura, List<String> union) {
        int flags() {
            return (other ? 1 : 0) | (aura ? 2 : 0);
        }
    }

    private void applyCounts(PlayerLane lane, Counts counts) {
        int previousStacks = currentStacks;
        realStacks = counts.real;
        currentStacks = counts.effective;
        onStacksChanged(lane, previousStacks, currentStacks);
    }

    private Counts counts(PlayerLane lane) {
        if (lane == null) {
            return new Counts(realStacks, 0);
        }
        long count = lane.towers().stream()
                .filter(tower -> tower != this)
                .filter(tower -> ownerPlayer().equals(tower.ownerPlayer()))
                .filter(this::isStackFamily)
                .count();
        int real = Math.min(maxStacks(), (int) count);
        boolean friend = augmentSnapshot().has(FRIENDSHIP) && lane.towers().stream()
                .anyMatch(other -> other instanceof AnimalStackTower && ownerPlayer().equals(other.ownerPlayer())
                        && !isStackFamily(other));
        return new Counts(real, Math.min(maxStacks(), real + (friend ? 1 : 0)));
    }

    static void refreshAnimalStacks(PlayerLane lane) {
        if (lane == null) {
            return;
        }
        if (CombatRuntime.enabled() && Pack.refresh(lane)) return;
        for (Tower tower : lane.towers()) {
            if (tower instanceof AnimalStackTower animalTower) {
                animalTower.refreshStacks(lane);
            }
        }
        for (Tower tower : lane.towers()) {
            if (tower instanceof AnimalStackTower animalTower && !animalTower.advanced()) {
                animalTower.applyLeaders(lane, animalTower.leaders(lane, AnimalStackTower::atMaxStacks));
            }
        }
    }

    private Leaders leaders(PlayerLane lane, Predicate<AnimalStackTower> full) {
        List<String> livingLeaders = lane.towers().stream()
                .filter(AnimalStackTower.class::isInstance).map(AnimalStackTower.class::cast)
                .filter(other -> ownerPlayer().equals(other.ownerPlayer()) && !other.advanced() && other.health() > 0 && other.isLeader())
                .map(other -> other.type().id()).distinct().sorted().toList();
        List<String> union = augmentSnapshot().has(UNION)
                && livingLeaders.size() >= (int) augmentSnapshot().parameter(UNION, "requiredLeaderKinds", 3)
                ? livingLeaders : List.of();
        return new Leaders(hasOtherLivingLeader(lane),
                !isLeader() && health() > 0.0 && findActiveLeader(lane, full) != null, union);
    }

    private void applyLeaders(PlayerLane lane, Leaders next) {
        double previousMaxHealth = currentMaxHealth();
        List<String> previousUnion = unionLeaders;
        boolean previousLeaderExists = livingLeaderExists;
        boolean previousAuraActive = leaderAuraActive;
        unionLeaders = next.union;
        livingLeaderExists = next.other;
        leaderAuraActive = next.aura;
        if (previousAuraActive != leaderAuraActive && previousUnion.isEmpty() && unionLeaders.isEmpty()) {
            onLeaderAuraChanged(lane, previousAuraActive, leaderAuraActive);
        }
        if (!previousUnion.equals(unionLeaders)) {
            syncHealth(health() * currentMaxHealth() / Math.max(1.0, previousMaxHealth));
        }
        if (previousLeaderExists != livingLeaderExists || previousAuraActive != leaderAuraActive
                || !previousUnion.equals(unionLeaders)) {
            onStateChanged(lane);
        }
    }

    /** Resolve the whole board before applying any HP or entity changes. */
    private static final class Pack {
        private static final List<String> KINDS = List.of(
                AnimalTowers.T4_FOX_LEADER_TOWER.id(), AnimalTowers.T4_PIG_LEADER_TOWER.id(),
                AnimalTowers.T4_RABBIT_LEADER_TOWER.id(), AnimalTowers.T4_WOLF_LEADER_TOWER.id());

        private record Row(AnimalStackTower tower, int owner, int family, int cap, int flags, Vec3 center,
                           double radius, int required) {
            boolean stable(PlayerLane lane) {
                return (tower.health() > 0) == ((flags & 2) != 0) && center.equals(tower.center(lane));
            }
        }

        private static List<String> union(int mask) {
            if (mask == 0) return List.of();
            var result = new ArrayList<String>(4);
            for (int i = 0; i < KINDS.size(); i++) {
                if ((mask & (1 << i)) != 0) result.add(KINDS.get(i));
            }
            return List.copyOf(result);
        }

        private static int mask(List<String> leaders) {
            int result = 0;
            for (String id : leaders) result |= 1 << KINDS.indexOf(id);
            return result;
        }

        static boolean refresh(PlayerLane lane) {
            if (lane.towers().size() < 2) return false;
            var rows = new ArrayList<Row>();
            var owners = new HashMap<UUID, Integer>();
            for (Tower tower : lane.towers()) {
                if (!(tower instanceof AnimalStackTower animal)) {
                    if (KINDS.contains(tower.type().id())) return false;
                    continue;
                }
                // ADV uses a persistent roster and counts actual deaths, not board membership.
                Class<?> type = animal.getClass();
                if (animal.advanced() || (type != FoxTower.class && type != PigTower.class
                        && type != WolfTower.class && type != RabbitTower.class)) return false;
                int family = KINDS.indexOf(animal.leaderType().id());
                if (family < 0 || animal.ownerPlayer() == null || animal.maxStacks() < 0) return false;
                int owner = owners.computeIfAbsent(animal.ownerPlayer(), ignored -> owners.size());
                var augments = animal.augmentSnapshot();
                int flags = (animal.isLeader() ? 1 : 0) | (animal.health() > 0 ? 2 : 0)
                        | (augments.has(FRIENDSHIP) ? 4 : 0) | (augments.has(UNION) ? 8 : 0);
                double radius = Math.max(0.0, animal.leaderValue("leaderAuraRadius"));
                Vec3 point = animal.center(lane);
                if (!Double.isFinite(radius) || !Double.isFinite(point.x) || !Double.isFinite(point.y)
                        || !Double.isFinite(point.z)) return false;
                rows.add(new Row(animal, owner, family, animal.maxStacks(), flags, point, radius,
                        (int) augments.parameter(UNION, "requiredLeaderKinds", 3)));
            }
            if (rows.size() < 2) return false;
            Counts[] counts = new Counts[rows.size()];
            Leaders[] leaders = new Leaders[rows.size()];
            try (var batch = CombatRuntime.lane(LaneBatch.Task.PACK, rows.size())) {
                if (batch == null) return false;
                for (var row : rows) {
                    batch.add(row.owner, row.family, row.cap, row.flags, row.required, row.radius,
                            row.center.x, row.center.y, row.center.z);
                }
                if (!batch.resolve()) return false;
                if (batch.compare() && !verify(lane, rows, batch)) return false;
                if (!batch.use(rows.size())) return false;
                for (int i = 0; i < rows.size(); i++) {
                    counts[i] = new Counts((int) batch.value(i, 0), (int) batch.value(i, 1));
                    int flags = (int) batch.value(i, 2);
                    leaders[i] = new Leaders((flags & 1) != 0, (flags & 2) != 0, union((int) batch.value(i, 3)));
                }
            }
            for (int i = 0; i < rows.size(); i++) rows.get(i).tower.applyCounts(lane, counts[i]);
            // A pig can regain life while its max HP grows. Re-evaluate leadership on that board.
            boolean stable = rows.stream().allMatch(row -> row.stable(lane));
            for (int i = 0; i < rows.size(); i++) {
                var animal = rows.get(i).tower;
                animal.applyLeaders(lane, stable ? leaders[i] : animal.leaders(lane, AnimalStackTower::atMaxStacks));
            }
            return true;
        }

        private static boolean verify(PlayerLane lane, List<Row> rows, LaneBatch batch) {
            var reference = new IdentityHashMap<AnimalStackTower, Counts>();
            for (var row : rows) reference.put(row.tower, row.tower.counts(lane));
            for (int i = 0; i < rows.size(); i++) {
                var animal = rows.get(i).tower;
                var counts = reference.get(animal);
                var leaders = animal.leaders(lane, other -> reference.get(other).effective >= other.maxStacks());
                if (!batch.verify(i, counts.real, counts.effective, leaders.flags(), mask(leaders.union))) return false;
            }
            return true;
        }
    }

    private boolean hasOtherLivingLeader(PlayerLane lane) {
        return lane != null && lane.towers().stream()
                .filter(tower -> tower != this)
                .filter(tower -> ownerPlayer().equals(tower.ownerPlayer()))
                .anyMatch(tower -> tower.health() > 0.0 && tower.type().id().equals(leaderType().id()));
    }

    private AnimalStackTower findActiveLeader(PlayerLane lane, Predicate<AnimalStackTower> full) {
        if (lane == null) {
            return null;
        }
        return lane.towers().stream()
                .filter(tower -> tower != this)
                .filter(tower -> ownerPlayer().equals(tower.ownerPlayer()))
                .filter(tower -> tower instanceof AnimalStackTower)
                .map(tower -> (AnimalStackTower) tower)
                .filter(tower -> tower.health() > 0.0)
                .filter(tower -> tower.type().id().equals(leaderType().id()))
                .filter(full)
                .filter(tower -> withinLeaderAura(lane, tower))
                .findFirst()
                .orElse(null);
    }

    private boolean withinLeaderAura(PlayerLane lane, AnimalStackTower leader) {
        double radius = Math.max(0.0, leaderValue("leaderAuraRadius"));
        return center(lane).distanceToSqr(leader.center(lane)) <= radius * radius;
    }

    private Vec3 center(PlayerLane lane) {
        if (lane != null && lane.arenaWorld() != null) {
            var currentEntity = entityId().isPresent() ? lane.arenaWorld().getEntity(entityId().getAsInt()) : null;
            if (currentEntity instanceof SemionTowerEntity towerEntity) {
                return towerEntity.position().add(0.0, towerEntity.getBbHeight() * 0.5, 0.0);
            }
        }
        return new Vec3(position().x() + 0.5, position().y() + 1.0, position().z() + 0.5);
    }
}
