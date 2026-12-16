package kim.biryeong.semiontd.tower.undead;

import kim.biryeong.semiontd.combat.CombatRule;
import kim.biryeong.semiontd.combat.CombatRuntime;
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
import net.minecraft.world.phys.Vec3;

/** Grants are permanent on receipt. Only the one-grant limit resets between waves. */
public abstract class LegacyRecipientTower extends EntityBackedTower {
    public record Snapshot(double attack, double health, double horse, double drowned, boolean received, boolean given) {}

    public static Snapshot snapshot(EntityBackedTower tower) {
        return new Snapshot(tower.getDataOrDefault(Stat.ATTACK.key, 0.0), tower.getDataOrDefault(Stat.HEALTH.key, 0.0),
                tower.getDataOrDefault(Stat.HORSE_ATTACK.key, 0.0), tower.getDataOrDefault(Stat.DROWNED_HEALTH.key, 0.0),
                tower instanceof LegacyRecipientTower recipient && recipient.received != null,
                tower.getDataOrDefault(GIVEN, false));
    }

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

    static void armGift(EntityBackedTower tower) {
        if (advanced(tower) && !tower.isTemporaryCopy() && tower.getData(GIVEN).isEmpty()) {
            tower.setData(GIVEN, false);
        }
    }

    static void give(EntityBackedTower skeleton, PlayerLane lane, boolean attack) {
        if (!advanced(skeleton) || lane == null || skeleton.isTemporaryCopy()
                || skeleton.getDataOrDefault(GIVEN, true)) return;
        skeleton.setData(GIVEN, true);
        String id = skeleton.type().id();
        double radius = TowerBalanceRuntime.ability(id, "legacyRadius");
        double ratio = TowerBalanceRuntime.ability(id, "legacyBonus");
        double flat = TowerBalanceRuntime.ability(id, attack ? "legacyHorseAttack" : "legacyDrownedHealth");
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
                .limit(2)
                .forEachOrdered(target -> {
                    target.receive(attack, ratio, flat, lane);
                    skeleton.runtimeEntity(lane).ifPresent(source ->
                            TowerVfxService.showSecondaryAttack(source, center(target, lane)));
                });
    }

    static void resetGift(EntityBackedTower tower) {
        if (advanced(tower)) tower.removeData(GIVEN);
    }

    static List<String> donorDetails(EntityBackedTower tower) {
        return List.of(tower.getDataOrDefault(GIVEN, false)
                ? "이번 전투에서는 더 이상 스택을 주지 않습니다."
                : "처음 쓰러질 때만 주변 좀비와 말에게 스택을 줍니다.");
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
        if (!CombatRuntime.enabled()) return amount > 0 && total(stat) + 1e-9 < stat.cap();
        double current = total(stat);
        double limit = stat.cap();
        return CombatRuntime.decide(CombatRule.LEGACY_ELIGIBLE, () -> amount > 0 && current + 1e-9 < limit ? 1 : 0,
                amount, current, limit) != 0;
    }

    protected final double legacyProgress() {
        if (CombatRuntime.enabled()) {
            Stat attack = attackStat();
            Stat health = healthStat();
            return CombatRuntime.decide(CombatRule.LEGACY_PROGRESS,
                    () -> Math.min(1.0, fractionOfCap(attack) + fractionOfCap(health)),
                    total(attack), attack.cap(), total(health), health.cap());
        }
        return Math.min(1.0, fractionOfCap(attackStat()) + fractionOfCap(healthStat()));
    }

    private double fractionOfCap(Stat stat) {
        double limit = stat.cap();
        return limit > 0 ? total(stat) / limit : 0.0;
    }

    private double addStack(Stat stat, double amount) {
        double previous = total(stat);
        double updated = CombatRuntime.cappedStack(previous, amount, stat.cap());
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
        syncHealth(CombatRuntime.enabled()
                ? CombatRuntime.decide(CombatRule.LEGACY_HEALTH,
                        () -> stat.flat ? hp + (updatedMax - previousMax) : hp / previousMax * updatedMax,
                        stat.flat ? 1 : 0, hp, previousMax, updatedMax)
                : stat.flat ? hp + (updatedMax - previousMax) : hp / previousMax * updatedMax);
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
        return CombatRuntime.enabled() ? CombatRuntime.decide(CombatRule.LEGACY_STAT,
                () -> base + (stat.flat ? bonus : original * bonus), base, stat.flat ? 1 : 0, bonus, original)
                : base + (stat.flat ? bonus : original * bonus);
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
        return List.of("누적 스택 · 공격력 +" + attack.display(total(attack))
                + " · 체력 +" + health.display(total(health)), current);
    }
}
