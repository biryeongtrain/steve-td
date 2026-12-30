package kim.biryeong.semiontd.tower.undead;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import kim.biryeong.semiontd.SemionTd;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import kim.biryeong.semiontd.entity.tower.vfx.TowerVfxService;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.tower.EntityBackedTower;
import kim.biryeong.semiontd.tower.Tower;
import kim.biryeong.semiontd.tower.TowerDataKey;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.adv.AdvTowers;
import kim.biryeong.semiontd.tower.description.TowerDescriptionTemplate;
import net.minecraft.resources.Identifier;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.phys.Vec3;

/** Grants are permanent on receipt. Only the one-grant limit resets between waves. */
public abstract class LegacyRecipientTower extends EntityBackedTower {
    static final String SHIELD = "job_undead_adv_towers_s";
    static final String SOLE_HEIR = "job_undead_adv_towers_g1";
    static final String RETURNED_LEGACY = "job_undead_adv_towers_p";

    private enum Stat {
        ATTACK("legacy_attack", "attackCap", false),
        HEALTH("legacy_health", "healthCap", false),
        HORSE_ATTACK("legacy_horse_attack", "horseAttackCap", true),
        DROWNED_HEALTH("legacy_drowned_health", "drownedHealthCap", true);

        final TowerDataKey<Double> key;
        final String capKey;
        final boolean flat;

        Stat(String name, String capKey, boolean flat) {
            this.key = TowerDataKey.of(Identifier.fromNamespaceAndPath(SemionTd.MOD_ID, name), Double.class);
            this.capKey = capKey;
            this.flat = flat;
        }

        double cap() {
            return TowerBalanceRuntime.ability("adv_undead_global", capKey);
        }

        String display(double amount) {
            return flat ? TowerDescriptionTemplate.formatNumber(amount) : percent(amount);
        }
    }

    private static final TowerDataKey<Boolean> GIVEN = TowerDataKey.of(
            Identifier.fromNamespaceAndPath(SemionTd.MOD_ID, "legacy_given"), Boolean.class);

    private record StackGain(Stat stat, double amount) {}

    private StackGain received;

    LegacyRecipientTower(TowerType type, UUID owner, TeamId team, int lane, GridPosition position) {
        super(type, owner, team, lane, position);
    }

    LegacyRecipientTower(TowerType type, UUID owner, TeamId team, int lane, GridPosition original, GridPosition current) {
        super(type, owner, team, lane, original, current);
    }

    private Stat attackStat() {
        return this instanceof UndeadAnimalTower ? Stat.HORSE_ATTACK : Stat.ATTACK;
    }

    private Stat healthStat() {
        return this instanceof UndeadDrownedTower ? Stat.DROWNED_HEALTH : Stat.HEALTH;
    }

    static boolean advanced(EntityBackedTower tower) {
        return AdvTowers.belongsTo(tower.type(), AdvTowers.Family.UNDEAD);
    }

    // Keep opening bonuses separate from permanent gifts so a skeleton can never pass borrowed power on.
    private record Share(double attack, double health) {}
    private static final TowerDataKey<Share> SHARE = TowerDataKey.of(
            Identifier.fromNamespaceAndPath(SemionTd.MOD_ID, "legacy_share"), Share.class);

    static void armGift(EntityBackedTower tower, PlayerLane lane) {
        if (!advanced(tower) || tower.isTemporaryCopy() || tower.hasData(GIVEN)) return;
        tower.setData(GIVEN, false);
        var snapshot = tower.augmentSnapshot();
        if (lane == null || !snapshot.has(RETURNED_LEGACY)) return;
        UUID id = snapshot.choice(RETURNED_LEGACY).primaryTargetId();
        if (id == null) return;
        for (Tower candidate : lane.towers()) {
            if (!(candidate instanceof LegacyRecipientTower source) || !advanced(source) || source.isTemporaryCopy()
                    || !tower.ownerPlayer().equals(source.ownerPlayer()) || tower.laneId() != source.laneId()
                    || !id.equals(source.logicalId())) continue;
            double ratio = snapshot.parameter(RETURNED_LEGACY, "shareRatio", .75);
            Share share = new Share(source.fractionOfCap(source.attackStat()) * Stat.ATTACK.cap() * ratio,
                    source.fractionOfCap(source.healthStat()) * Stat.HEALTH.cap() * ratio);
            double previous = tower.currentMaxHealth();
            tower.setData(SHARE, share);
            tower.syncHealth(tower.health() + (tower.currentMaxHealth() - previous));
            tower.onStateChanged(lane);
            return;
        }
    }

    static double sharedDamage(EntityBackedTower tower, double damage) {
        Share share = tower.getDataOrDefault(SHARE, null);
        return share == null ? damage : damage + tower.type().damage() * share.attack();
    }

    static double sharedHealth(EntityBackedTower tower, double health) {
        Share share = tower.getDataOrDefault(SHARE, null);
        return share == null ? health : health + tower.type().maxHealth() * share.health();
    }

    static void give(EntityBackedTower skeleton, PlayerLane lane, boolean attack) {
        if (!advanced(skeleton) || lane == null || skeleton.isTemporaryCopy()
                || skeleton.getDataOrDefault(GIVEN, true)) return;
        skeleton.setData(GIVEN, true);
        String id = skeleton.type().id();
        double radius = TowerBalanceRuntime.ability(id, "legacyRadius");
        boolean soleHeir = skeleton.augmentSnapshot().has(SOLE_HEIR);
        double multiplier = soleHeir ? skeleton.augmentSnapshot().parameter(SOLE_HEIR, "legacyMultiplier", 2) : 1;
        double ratio = multiplier * TowerBalanceRuntime.ability(id, "legacyBonus");
        double flat = multiplier * TowerBalanceRuntime.ability(id, attack ? "legacyHorseAttack" : "legacyDrownedHealth");
        Vec3 origin = center(skeleton, lane);
        // Ordered stream sorting preserves placement order when two distances are equal.
        lane.towers().stream()
                .filter(LegacyRecipientTower.class::isInstance).map(LegacyRecipientTower.class::cast)
                .filter(target -> advanced(target) && !target.isTemporaryCopy() && target.received == null)
                .filter(target -> skeleton.ownerPlayer().equals(target.ownerPlayer()) && skeleton.laneId() == target.laneId())
                .filter(target -> target.health() > 0 && !target.isDestroyed(lane))
                .filter(target -> target.canReceive(attack, ratio, flat))
                .filter(target -> center(target, lane).distanceToSqr(origin) <= radius * radius)
                .sorted(Comparator.comparingDouble(target -> center(target, lane).distanceToSqr(origin)))
                .limit(soleHeir ? 1 : 2)
                .forEachOrdered(target -> {
                    target.receive(attack, ratio, flat, lane);
                    skeleton.runtimeEntity(lane).ifPresent(source ->
                            TowerVfxService.showSecondaryAttack(source, center(target, lane)));
                });
    }

    static void resetGift(EntityBackedTower tower) {
        if (!advanced(tower)) return;
        tower.removeData(GIVEN);
        tower.removeData(SHARE);
    }

    static List<String> donorDetails(EntityBackedTower tower) {
        String status = tower.getDataOrDefault(GIVEN, false)
                ? "이번 전투에서는 더 이상 스택을 주지 않습니다."
                : tower.augmentSnapshot().has(SOLE_HEIR)
                ? "처음 쓰러질 때 가까운 좀비나 말 한 기에게만 스택을 줍니다."
                : "처음 쓰러질 때만 주변 좀비와 말에게 스택을 줍니다.";
        Share share = tower.getDataOrDefault(SHARE, null);
        if (share == null) return List.of(status);
        return List.of(status, "돌려받은 유산 · 공격력 +" + percent(share.attack()) + " · 체력 +" + percent(share.health()));
    }

    private static Vec3 center(EntityBackedTower tower, PlayerLane lane) {
        return tower.runtimeEntity(lane).map(SemionTowerEntity::position)
                .orElseGet(() -> new Vec3(tower.position().x() + 0.5, tower.position().y() + 1, tower.position().z() + 0.5));
    }

    private double total(Stat stat) {
        return Math.min(stat.cap(), getDataOrDefault(stat.key, 0.0));
    }

    private boolean canReceive(boolean attack, double ratio, double flat) {
        Stat stat = attack ? attackStat() : healthStat();
        double amount = stat.flat ? flat : ratio;
        return amount > 0 && total(stat) + 1e-9 < stat.cap();
    }

    protected final double legacyProgress() {
        return Math.min(1.0, fractionOfCap(attackStat()) + fractionOfCap(healthStat()));
    }

    private double fractionOfCap(Stat stat) {
        double limit = stat.cap();
        return limit > 0 ? total(stat) / limit : 0.0;
    }

    private double addStack(Stat stat, double amount) {
        double previous = total(stat);
        double updated = Math.min(previous + amount, stat.cap());
        setData(stat.key, updated);
        return updated - previous;
    }

    private void receive(boolean attack, double ratio, double flat, PlayerLane lane) {
        Stat stat = attack ? attackStat() : healthStat();
        double previousMax = currentMaxHealth();
        received = new StackGain(stat, addStack(stat, stat.flat ? flat : ratio));
        if (attack) return;

        // Preserve each donor's actual flat grant for a future drowned upgrade.
        // Until then, zombies and husks use only their percentage bonus.
        if (stat == Stat.HEALTH && !(this instanceof UndeadAnimalTower)) {
            addStack(Stat.DROWNED_HEALTH, flat);
        }
        double updatedMax = currentMaxHealth();
        double hp = health();
        syncHealth(stat.flat ? hp + (updatedMax - previousMax) : hp / previousMax * updatedMax);
        runtimeEntity(lane).ifPresent(entity -> entity.syncTowerState(this));
    }

    @Override
    protected void copyRuntimeStateFrom(Tower previousTower) {
        super.copyRuntimeStateFrom(previousTower);
        if (!advanced(this)) return;
        if (previousTower instanceof LegacyRecipientTower previous) received = previous.received;
        syncHealth(currentMaxHealth());
    }

    @Override
    public void resetForRound(PlayerLane lane) {
        received = null;
        super.resetForRound(lane);
    }

    @Override
    protected double builderCurrentMaxHealth() {
        if (!advanced(this)) return super.builderCurrentMaxHealth();
        Stat stat = healthStat();
        double bonus = total(stat);
        return applyTraitMaxHealth(applyStat(maxHealth(), stat, bonus, type().maxHealth()));
    }

    private static double applyStat(double base, Stat stat, double bonus, double original) {
        return base + (stat.flat ? bonus : original * bonus);
    }

    private double shieldReduction() {
        if (!advanced(this) || !augmentSnapshot().has(SHIELD)
                || !(hasData(attackStat().key) || hasData(healthStat().key))) return 0;
        return augmentSnapshot().parameter(SHIELD, "damageReduction", .12);
    }

    @Override
    public double modifyIncomingDamage(SemionTowerEntity entity, DamageSource source, double damage) {
        return damage * (1 - shieldReduction());
    }

    @Override
    public double modifyAttackDamage(SemionTowerEntity entity, SemionMonsterEntity target, double damage) {
        if (!advanced(this)) return damage;
        Stat stat = attackStat();
        double bonus = total(stat);
        return applyStat(damage, stat, bonus, type().damage());
    }

    @Override
    public List<String> runtimeDetailLines() {
        if (!advanced(this)) return super.runtimeDetailLines();
        Stat attack = attackStat();
        Stat health = healthStat();
        String current = received == null ? "이번 전투에서 받은 스택 없음"
                : "이번 전투 획득 · " + (received.stat() == attack ? "공격력" : "체력")
                + " +" + received.stat().display(received.amount());
        String totals = "누적 스택 · 공격력 +" + attack.display(total(attack)) + " · 체력 +" + health.display(total(health));
        double reduction = shieldReduction();
        if (reduction == 0) return List.of(totals, current);
        return List.of(totals, current, "뼈 방패 · 받는 피해 -" + percent(reduction));
    }
}
