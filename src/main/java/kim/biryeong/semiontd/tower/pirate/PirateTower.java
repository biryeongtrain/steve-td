package kim.biryeong.semiontd.tower.pirate;

import kim.biryeong.semiontd.combat.CombatRule;
import kim.biryeong.semiontd.combat.CombatRuntime;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import kim.biryeong.semiontd.api.SemionTdApi;
import kim.biryeong.semiontd.api.area.AreaEffectOutcome;
import kim.biryeong.semiontd.api.area.AreaVfxSpec;
import kim.biryeong.semiontd.api.area.AreaVfxStyles;
import kim.biryeong.semiontd.api.area.MonsterAreaEffectRequest;
import kim.biryeong.semiontd.api.area.TowerAreaEffectRequest;
import kim.biryeong.semiontd.api.area.TowerAreaTargetMode;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.effect.TimedEffectType;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.tower.EntityBackedTower;
import kim.biryeong.semiontd.tower.ProductionTower;
import kim.biryeong.semiontd.tower.Tower;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.area.AreaEffectIds;
import kim.biryeong.semiontd.tower.area.TowerAreaDamage;
import kim.biryeong.semiontd.tower.hero.FakePlayerTowerVisuals;

public final class PirateTower extends ProductionTower {
    private static final net.minecraft.resources.Identifier SOUL_REAVER_HASTE = net.minecraft.resources.Identifier.fromNamespaceAndPath("semion-td", "pirate/soul_reaver_haste");
    private static final net.minecraft.resources.Identifier ANCHOR_GUARD = net.minecraft.resources.Identifier.fromNamespaceAndPath("semion-td", "pirate/anchor_guard");
    private static final net.minecraft.resources.Identifier DECKHAND_OPENING_DAMAGE = net.minecraft.resources.Identifier.fromNamespaceAndPath("semion-td", "pirate/deckhand_opening_damage");
    private boolean firstIronAttack = true;
    private int parrotOpeningAttacks;
    private boolean chestReady;
    private boolean chestCashedOut;
    private int chestRoundsReduced;
    private double anchorBonus;
    /** Capture the settled wallet, permanent gains and ability configuration after beginWave. */
    public double[][] combatProfile(int owner, int seed) {
        if (seed < 0) throw new IllegalArgumentException("Expected a nonnegative combat seed");
        var player = PirateStates.player(ownerPlayer());
        var cards = augmentSnapshot();
        int shots = PirateAugments.pendingCannonShots(ownerPlayer());
        int role = 0;
        var types = PirateTowers.all();
        for (int index = 0; index < types.size(); index++) {
            if (PirateTowers.matches(type(), types.get(index))) role = index + 1;
        }
        if (role == 0) throw new IllegalArgumentException("Unknown pirate tower " + type().id());
        return new double[][] {
                {role,
                        owner,
                        isTemporaryCopy() ? 1 : 0},
                {health(),
                        permanentFlatDamageBonus(),
                        seed},
                {player == null ? 0 : player.economy().diamond(),
                        player == null ? 0 : player.economy().emerald(),
                        PirateStates.diamondSpent(ownerPlayer())},
                {PirateStates.emeraldSpent(ownerPlayer()),
                        anchorBonus,
                        slotWeight() > 0 && !isAugmentTower() ? 1 : 0},
                {ability("openingDamageBonus", 0),
                        abilityInt("openingDamageTicks", 0),
                        ability("splashRatio", 0)},
                {ability("splashRadius", 0),
                        ability("deathHaste", 0),
                        abilityInt("deathHasteTicks", 0)},
                {ability("deathHasteRadius", 0),
                        ability("positiveBuffMultiplier", 1),
                        ability("firstAttackMultiplier", 1)},
                {ability("firstAttackSlow", 0),
                        abilityInt("firstAttackSlowTicks", 0),
                        abilityInt("openingAttackCount", 0)},
                {ability("openingDamageMultiplier", 1),
                        ability("openingRangeBonus", 0),
                        ability("damagePerHundredDiamond", 0)},
                {ability("damageBonusCap", 0),
                        ability("speedPerHundredEmerald", 0),
                        ability("speedBonusCap", 0)},
                {ability("spendStep", 0),
                        ability("healthPerStep", 0),
                        ability("damagePerStep", 0)},
                {ability("lostHealthThreshold", 0),
                        ability("lostHealthRatio", 0),
                        ability("damageReduction", 0)},
                {abilityInt("durationTicks", 0),
                        ability("radius", 0),
                        abilityInt("maxStacks", 0)},
                {abilityInt("incomeBonus", 0),
                        abilityInt("incomeMin", 0),
                        abilityInt("incomeMax", 0)},
                {cards.has(PirateAugments.FLEET) ? (int) cards.parameter(PirateAugments.FLEET, "openingAttacks", 5) : 0,
                        cards.has(PirateAugments.FLEET) ? (int) cards.parameter(PirateAugments.FLEET, "shotSpacingTicks", 4) : 0,
                        cards.has(PirateAugments.FLEET) ? (int) cards.parameter(PirateAugments.FLEET, "extraShots", 2) : 0},
                {cards.has(PirateAugments.FLEET) ? cards.parameter(PirateAugments.FLEET, "radius", 2.5) : 0,
                        cards.has(PirateAugments.FLEET) ? cards.parameter(PirateAugments.FLEET, "damageRatio", 0.8) : 0,
                        cards.has(PirateAugments.FLEET) ? (int) cards.parameter(PirateAugments.FLEET, "maxTargets", 12) : 0},
                {cards.has(PirateAugments.CANNON) ? (int) cards.parameter(PirateAugments.CANNON, "shots", 5) : 0,
                        cards.has(PirateAugments.CANNON) ? cards.parameter(PirateAugments.CANNON, "damageRatio", 1.6) : 0,
                        cards.has(PirateAugments.CANNON) ? cards.parameter(PirateAugments.CANNON, "radius", 3) : 0},
                {cards.has(PirateAugments.CANNON) ? (int) cards.parameter(PirateAugments.CANNON, "maxTargets", 12) : 0,
                        cards.has(PirateAugments.CANNON) ? (int) cards.parameter(PirateAugments.CANNON, "intervalTicks", 40) : 0,
                        PirateAugments.cannonStacks(ownerPlayer()) + (shots > 0 ? 1 : 0)},
                {chestRoundProgress(currentRound()),
                        abilityInt("rounds", 0),
                        ability("cashout", 0)},
                {cards.has(PirateAugments.LOOT) ? 1 : 0,
                        cards.has(PirateAugments.LOCKSMITH) ? cards.parameter(PirateAugments.LOCKSMITH, "rewardBonus", 0.5) : 0,
                        cards.has(PirateAugments.LOCKSMITH) ? (int) cards.parameter(PirateAugments.LOCKSMITH, "roundReduction", 1) : 0},
                {cards.has(PirateAugments.CANNON) ? (int) cards.parameter(PirateAugments.CANNON, "chestsPerStack", 3) : 0,
                        cards.has(PirateAugments.CANNON) ? (int) cards.parameter(PirateAugments.CANNON, "diamondReward", 100) : 0,
                        PirateAugments.opened(ownerPlayer())},
                {ability("saleHealthBonus", 0),
                        ability("saleDamageBonus", 0),
                        ability("saleBonus", 0)},
                {ability("saleBonusCap", 0),
                        abilityInt("chestRoundReduction", 0),
                        player == null ? 0 : 1},
                {sellRefundAmount(),
                        shots > 0 ? 1 : 0,
                        chestCashedOut ? 1 : 0}
        };
    }

    int remainingParrotAttacks() {
        return parrotOpeningAttacks;
    }

    boolean hasIronOpening() {
        return PirateTowers.matches(type(), PirateTowers.IRON_SWORDSMAN) && firstIronAttack;
    }

    public PirateTower(TowerType type, UUID owner, TeamId team, int lane, GridPosition position) { super(type, owner, team, lane, position); }
    public PirateTower(TowerType type, UUID owner, TeamId team, int lane, GridPosition original, GridPosition current) { super(type, owner, team, lane, original, current); }
    @Override protected void configureEntityAfterSpawn(SemionTowerEntity entity, PlayerLane lane) { super.configureEntityAfterSpawn(entity, lane); if (PirateTowers.isPlayerVisual(type())) { entity.setInvisible(true); entity.setCustomNameVisible(false); FakePlayerTowerVisuals.attach(entity, this); } }
    @Override public void tick(PlayerLane lane) { super.tick(lane); if (PirateTowers.isPlayerVisual(type())) FakePlayerTowerVisuals.tick(this); if (chestReady && PirateTowers.isChest(type())) cashOutChest(lane); }
    @Override public void onRemoved(PlayerLane lane) { if (PirateTowers.isPlayerVisual(type())) FakePlayerTowerVisuals.remove(this); super.onRemoved(lane); }
    @Override protected void copyRuntimeStateFrom(Tower previousTower) { super.copyRuntimeStateFrom(previousTower); if (previousTower instanceof PirateTower pirateTower) { chestReady = pirateTower.chestReady; chestRoundsReduced = pirateTower.chestRoundsReduced; anchorBonus = pirateTower.anchorBonus; parrotOpeningAttacks = pirateTower.parrotOpeningAttacks; } }
    @Override public long sellRefundAmount() { return Math.round(paidMineralCost() * .5); }
    @Override public void onWaveStarted(PlayerLane lane, int round) { super.onWaveStarted(lane, round); PirateAugments.startTowerWave(this); firstIronAttack = true; if (PirateTowers.isParrot(type())) { parrotOpeningAttacks = abilityInt("openingAttackCount", 3); runtimeEntity(lane).ifPresent(SemionTowerEntity::refreshCombatStats); } if (PirateTowers.isDeckhand(type())) runtimeEntity(lane).ifPresent(entity -> entity.refreshTimedEffect(TimedEffectType.TOWER_DAMAGE_BONUS, DECKHAND_OPENING_DAMAGE, ability("openingDamageBonus", .5), abilityTicks("openingDamageTicks", 120))); if (PirateTowers.isAnchor(type())) applyAnchorGuard(lane); refreshEconomyStats(lane); }
    public void onRoundEnded(PlayerLane lane, int round) { if (!PirateTowers.isChest(type()) || chestReady || chestCashedOut || chestRoundProgress(round) < abilityInt("rounds", 5)) return; chestReady = true; cashOutChest(lane, round); }
    @Override public void onDeath(PlayerLane lane) { if (PirateTowers.isPlayerVisual(type())) FakePlayerTowerVisuals.remove(this); if (PirateTowers.matches(type(), PirateTowers.SOUL_REAVER_DECKHAND)) applySoulReaverHaste(lane); super.onDeath(lane); }
    @Override public void onSold(PlayerLane lane) { if (PirateTowers.isChest(type())) applyChestSaleBonus(lane); }
    @Override public double effectBaseMaxHealth() { return super.effectBaseMaxHealth() + economyHealthBonus(); }
    @Override public double permanentMaxHealthBonus() { double bonus = super.permanentMaxHealthBonus(); return PirateTowers.isSwordsman(type()) ? bonus * ability("positiveBuffMultiplier", PirateTowers.matches(type(), PirateTowers.IRON_SWORDSMAN) ? 2.0 : 1.5) : bonus; }
    @Override public double permanentFlatDamageBonus() { double bonus = super.permanentFlatDamageBonus(); return PirateTowers.isSwordsman(type()) ? bonus * ability("positiveBuffMultiplier", PirateTowers.matches(type(), PirateTowers.IRON_SWORDSMAN) ? 2.0 : 1.5) : bonus; }
    @Override public double adjustIncomingTimedEffectMagnitude(TimedEffectType type, double magnitude) { return magnitude <= 0 || !PirateTowers.isSwordsman(type()) ? magnitude : magnitude * ability("positiveBuffMultiplier", PirateTowers.matches(type(), PirateTowers.IRON_SWORDSMAN) ? 2.0 : 1.5); }
    @Override
    public double modifyAttackDamage(SemionTowerEntity source, SemionMonsterEntity target, double damage) {
        double result = damage + economyDamageBonus();
        if (PirateTowers.isParrot(type())) {
            var player = PirateStates.player(ownerPlayer());
            if (player != null) {
                double fallback = PirateTowers.matches(type(), PirateTowers.PARROT) ? .02
                        : PirateTowers.matches(type(), PirateTowers.ONE_EYED_PARROT) ? .035 : .05;
                result *= 1 + PirateCombat.wealth(player.economy().diamond(),
                        ability("damagePerHundredDiamond", fallback), ability("damageBonusCap", 5));
            }
            if (parrotOpeningAttacks > 0) result = PirateCombat.scale(result, ability("openingDamageMultiplier", 2.5));
        }
        if (PirateTowers.matches(type(), PirateTowers.IRON_SWORDSMAN) && firstIronAttack) {
            result = PirateCombat.scale(result, ability("firstAttackMultiplier", 2));
        }
        if (PirateTowers.matches(type(), PirateTowers.GUIDE) && currentMaxHealth() >= ability("lostHealthThreshold", 1200)
                && target != null && target.runtimeMonster() != null) {
            var m = target.runtimeMonster();
            result += PirateCombat.wound(m.maxHealth(), m.health(), ability("lostHealthRatio", .035));
        }
        return result;
    }

    @Override
    public int adjustAttackInterval(int base) {
        if (!PirateTowers.matches(type(), PirateTowers.CAPABLANCA)) return base;
        var player = PirateStates.player(ownerPlayer());
        if (player == null) return base;
        long gems = player.economy().emerald();
        double cap = ability("speedBonusCap", 1);
        double rate = ability("speedPerHundredEmerald", .05);
        if (!CombatRuntime.enabled()) return Math.max(1, (int) Math.round(base / (1 + Math.min(cap, gems / 100 * rate))));
        return (int) CombatRuntime.decide(CombatRule.PIRATE_PERIOD,
                () -> Math.max(1, (int) Math.round(base / (1 + Math.min(cap, gems / 100 * rate)))), base, gems, rate, cap);
    }

    @Override
    public double adjustAttackRange(double base) {
        if (!PirateTowers.isParrot(type()) || parrotOpeningAttacks <= 0) return base;
        double bonus = ability("openingRangeBonus", 10);
        if (!CombatRuntime.enabled()) return base + bonus;
        return CombatRuntime.decide(CombatRule.PIRATE_REACH, () -> base + bonus, base, bonus);
    }
    @Override
    public void onAttackResolved(SemionTowerEntity source, SemionMonsterEntity target, double attempted,
                                 double outgoing, double dealt, boolean killed) {
        super.onAttackResolved(source, target, attempted, outgoing, dealt, killed);
        PirateAugments.onAttack(this, source, target, dealt);
        if (PirateTowers.isParrot(type()) && parrotOpeningAttacks > 0) {
            parrotOpeningAttacks--;
            if (parrotOpeningAttacks == 0 && source != null) source.refreshCombatStats();
        }
        if (PirateTowers.matches(type(), PirateTowers.IRON_SWORDSMAN) && firstIronAttack) {
            firstIronAttack = false;
            target.applyTimedEffect(TimedEffectType.MONSTER_MOVE_SPEED_REDUCTION,
                    ability("firstAttackSlow", .80), abilityTicks("firstAttackSlowTicks", 40));
        }
        boolean lookout = PirateTowers.matches(type(), PirateTowers.LOOKOUT_DECKHAND);
        double ratio = lookout ? ability("splashRatio", .5)
                : PirateTowers.matches(type(), PirateTowers.SOUL_REAVER_DECKHAND) ? ability("splashRatio", .6)
                : PirateTowers.matches(type(), PirateTowers.FIRST_NAVIGATOR) ? ability("splashRatio", .8) : 0;
        // The hit position is still valid after a lethal hit. aroundTarget excludes the primary by UUID.
        if (ratio > 0 && target != null && (killed || target.isAlive())) {
            TowerAreaDamage.applyResolved(this, source, MonsterAreaEffectRequest.aroundTarget(
                    AreaEffectIds.tower(this, "splash"), source, target, ability("splashRadius", lookout ? 1.5 : 2),
                    AreaVfxSpec.onTrigger(AreaVfxStyles.SPLASH)), ignored -> PirateCombat.scale(outgoing, ratio), true,
                    (ignored, areaDamage, dead) -> { });
        }
    }
    @Override public void onKill(SemionTowerEntity source, SemionMonsterEntity target, double damage) { super.onKill(source, target, damage); if (!PirateTowers.isDeckhand(type())) return; var player = PirateStates.player(ownerPlayer()); if (player == null) return; int min = abilityInt("incomeMin", PirateTowers.matches(type(), PirateTowers.DECKHAND) ? 1 : PirateTowers.matches(type(), PirateTowers.LOOKOUT_DECKHAND) ? 2 : 3); int max = Math.max(min, abilityInt("incomeMax", PirateTowers.matches(type(), PirateTowers.DECKHAND) ? 2 : PirateTowers.matches(type(), PirateTowers.LOOKOUT_DECKHAND) ? 3 : 5)); player.economy().addDiamond(min + PirateStates.draw(ownerPlayer(), max - min + 1)); PirateStates.grantFerrymanIncome(player); }
    @Override public List<String> runtimeDetailLines() { List<String> lines = new ArrayList<>(); if (augmentSnapshot().has(PirateAugments.LOOT)) lines.add("보물상자 무료권: " + (PirateAugments.freeChestAvailable(ownerPlayer()) ? "1장" : "없음")); if (augmentSnapshot().has(PirateAugments.CANNON)) lines.add("함포: " + PirateAugments.cannonStacks(ownerPlayer()) + "중첩"); if (PirateTowers.isAdmiral(type())) lines.add("제독 누적 소비: " + PirateStates.admiralProgress(ownerPlayer()) + "/" + abilityInt(PirateTowers.ADMIRAL, "spendThreshold", 200)); if (PirateTowers.isParrot(type()) && parrotOpeningAttacks > 0) lines.add("앵무 개시 강화: 남은 공격 " + parrotOpeningAttacks + "회"); if (PirateTowers.isHelmsman(type())) lines.add("이번 라운드 소비: 다이아 " + PirateStates.diamondSpent(ownerPlayer()) + ", 에메랄드 " + PirateStates.emeraldSpent(ownerPlayer())); if (PirateTowers.isChest(type())) { int required = abilityInt("rounds", 5); String shortened = chestRoundsReduced > 0 ? " (뱃노래 단축 +" + chestRoundsReduced + ")" : ""; lines.add(chestReady ? "보물상자: 회수 대기" : "보물상자 경과: " + Math.min(required, chestRoundProgress(currentRound())) + "/" + required + " 라운드" + shortened); } if (PirateTowers.isAnchor(type())) lines.add("닻 피해 감소 보너스: " + Math.round(anchorBonus * 1000) / 10.0 + "%"); return List.copyOf(lines); }
    public void refreshEconomyStats(PlayerLane lane) { syncMaxHealth(effectBaseMaxHealth(), true); onStateChanged(lane); }
    public static void triggerAdmiralEffects(PlayerLane lane, UUID owner) {
        if (lane == null || owner == null) return;
        lane.towers().stream().filter(PirateTower.class::isInstance).map(PirateTower.class::cast)
                .filter(tower -> owner.equals(tower.ownerPlayer()) && PirateTowers.isAdmiral(tower.type()))
                .forEach(tower -> tower.triggerAdmiral(lane));
    }
    public static void notifyTowerSold(PlayerLane lane, Tower sold) {
        if (lane == null || sold == null) return;
        List<PirateTower> pirateTowers = List.copyOf(lane.towers()).stream().filter(PirateTower.class::isInstance).map(PirateTower.class::cast).toList();
        pirateTowers.stream()
                .filter(tower -> PirateTowers.isAnchor(tower.type()) && tower.teamId() == sold.teamId() && distanceSquared(tower, sold) <= tower.ability("radius", 2) * tower.ability("radius", 2))
                .forEach(tower -> tower.anchorBonus = PirateCombat.guard(tower.anchorBonus,
                        tower.ability("saleBonus", .001), tower.ability("saleBonusCap", .10)));
        if (sold instanceof PirateTower singer && PirateTowers.isBoatSinger(singer.type())) {
            int reduction = singer.abilityInt("chestRoundReduction", PirateTowers.matches(singer.type(), PirateTowers.SWEET_BOAT_SINGER) ? 2 : 1);
            pirateTowers.stream()
                    .filter(tower -> PirateTowers.isChest(tower.type()) && singer.ownerPlayer().equals(tower.ownerPlayer()))
                    .forEach(chest -> {
                        chest.runtimeEntity(lane).ifPresent(PirateTowerVfx::showChestAcceleration);
                        chest.advanceChestTimer(lane, reduction);
                    });
        }
    }
    private void triggerAdmiral(PlayerLane lane) {
        List<Integer> effects = new ArrayList<>(List.of(0, 1, 2));
        Collections.shuffle(effects);
        int count = abilityInt("effectCount", PirateTowers.matches(type(), PirateTowers.GOLDEN_ADMIRAL) ? 2 : 1);
        for (int index = 0; index < count; index++) applyAdmiralEffect(lane, effects.get(index));
    }
    private void applyAdmiralEffect(PlayerLane lane, int effect) {
        var player = PirateStates.player(ownerPlayer());
        if (effect == 0 && player != null) {
            player.economy().addDiamond(Math.round(java.util.concurrent.ThreadLocalRandom.current().nextBoolean()
                    ? ability(PirateTowers.ADMIRAL, "paybackLow", 50)
                    : ability(PirateTowers.ADMIRAL, "paybackHigh", 75)));
            PirateStates.grantFerrymanIncome(player);
            runtimeEntity(lane).ifPresent(PirateTowerVfx::showAdmiralDiamondGain);
            return;
        }
        List<Tower> targets = lane.towers().stream()
                .filter(tower -> ownerPlayer().equals(tower.ownerPlayer()))
                .toList();
        if (effect == 1) {
            double bonus = java.util.concurrent.ThreadLocalRandom.current().nextBoolean()
                    ? ability(PirateTowers.ADMIRAL, "maxHealthBonusLow", 2)
                    : ability(PirateTowers.ADMIRAL, "maxHealthBonusHigh", 4);
            targets.forEach(target -> {
                target.addPermanentMaxHealthBonus(bonus, lane);
                showAdmiralStatGain(lane, target);
            });
            return;
        }
        double bonus = ability(PirateTowers.ADMIRAL, "damageBonus", .5);
        targets.forEach(target -> {
            target.addPermanentFlatDamageBonus(bonus, lane);
            showAdmiralStatGain(lane, target);
        });
    }
    private void applySoulReaverHaste(PlayerLane lane) {
        runtimeEntity(lane).ifPresent(source -> SemionTdApi.areaEffects().applyToTowers(
                TowerAreaEffectRequest.aroundTower(SOUL_REAVER_HASTE, source, ability("deathHasteRadius", 5), TowerAreaTargetMode.REGISTERED, AreaVfxSpec.onTrigger(AreaVfxStyles.PULSE))
                        .withFilter(target -> target.tower().teamId() == teamId()),
                target -> {
                    SemionTowerEntity entity = target.entity().orElse(null);
                    return entity != null && entity.applyTimedEffect(TimedEffectType.TOWER_ATTACK_SPEED_BONUS, SOUL_REAVER_HASTE, ability("deathHaste", .40), abilityTicks("deathHasteTicks", 60))
                            ? AreaEffectOutcome.APPLIED : AreaEffectOutcome.UNCHANGED;
                }));
    }
    private void applyAnchorGuard(PlayerLane lane) {
        runtimeEntity(lane).ifPresent(source -> {
            double base = ability("damageReduction", PirateTowers.matches(type(), PirateTowers.DROPPED_ANCHOR) ? .01 : PirateTowers.matches(type(), PirateTowers.DEEP_ANCHOR) ? .02 : .05);
            int ticks = abilityTicks("durationTicks", PirateTowers.matches(type(), PirateTowers.DROPPED_ANCHOR) ? 80 : PirateTowers.matches(type(), PirateTowers.DEEP_ANCHOR) ? 140 : 240);
            SemionTdApi.areaEffects().applyToTowers(TowerAreaEffectRequest.aroundTower(ANCHOR_GUARD, source, ability("radius", 2), TowerAreaTargetMode.REGISTERED, AreaVfxSpec.onTrigger(AreaVfxStyles.PULSE))
                    .withFilter(target -> target.tower().teamId() == teamId() && isSelectedAnchorFor(lane, target.tower())), target -> {
                SemionTowerEntity entity = target.entity().orElse(null);
                if (entity == null) return AreaEffectOutcome.UNCHANGED;
                boolean applied = entity.applyTimedEffect(TimedEffectType.TOWER_DAMAGE_REDUCTION, anchorGuardSource(), base + anchorBonus, ticks);
                if (applied) PirateTowerVfx.showAnchorGuard(entity);
                return applied ? AreaEffectOutcome.APPLIED : AreaEffectOutcome.UNCHANGED;
            });
        });
    }
    private void cashOutChest(PlayerLane lane) {
        cashOutChest(lane, currentRound());
    }
    private void cashOutChest(PlayerLane lane, int round) {
        if (chestCashedOut || lane == null || !lane.towers().contains(this)) return;
        var player = PirateStates.player(ownerPlayer());
        if (player != null && lane.removeTower(this)) {
            chestCashedOut = true;
            chestReady = false;
            long reward = abilityInt("cashout", PirateTowers.matches(type(), PirateTowers.SHABBY_CHEST) ? 90 : PirateTowers.matches(type(), PirateTowers.EMPIRE_CHEST) ? 200 : PirateTowers.matches(type(), PirateTowers.DEEP_CHEST) ? 250 : 600);
            player.economy().addDiamond(PirateAugments.maturityReward(this, reward));
            clearPermanentStatBonuses(lane);
            player.economy().addDiamond(sellRefundAmount());
            PirateStates.grantFerrymanIncome(player);
            notifyTowerSold(lane, this);
            onSold(lane);
            PirateAugments.onMatured(lane, this, round);
        }
    }
    private void applyChestSaleBonus(PlayerLane lane) {
        List<Tower> ownedTowers = lane.towers().stream()
                .filter(tower -> tower != this && ownerPlayer().equals(tower.ownerPlayer()))
                .toList();
        if (ownedTowers.isEmpty()) return;
        if (PirateTowers.matches(type(), PirateTowers.EMPIRE_CHEST)) {
            ownedTowers.get(PirateStates.draw(ownerPlayer(), ownedTowers.size()))
                    .addPermanentFlatDamageBonus(ability("saleDamageBonus", 1), lane);
            return;
        }
        if (PirateTowers.matches(type(), PirateTowers.FANTASY_CHEST)) ownedTowers.forEach(tower -> tower.addPermanentMaxHealthBonus(ability("saleHealthBonus", 10), lane));
        else ownedTowers.get(PirateStates.draw(ownerPlayer(), ownedTowers.size()))
                .addPermanentMaxHealthBonus(ability("saleHealthBonus", PirateTowers.matches(type(), PirateTowers.SHABBY_CHEST) ? 5 : 10), lane);
    }
    private static double distanceSquared(Tower first, Tower second) {
        double x = first.position().x() - second.position().x();
        double y = first.position().y() - second.position().y();
        double z = first.position().z() - second.position().z();
        if (!CombatRuntime.enabled()) return x * x + y * y + z * z;
        return CombatRuntime.decide(CombatRule.PIRATE_DIST, () -> x * x + y * y + z * z, x, y, z);
    }

    private static void showAdmiralStatGain(PlayerLane lane, Tower tower) { if (tower instanceof EntityBackedTower entityBackedTower) entityBackedTower.runtimeEntity(lane).ifPresent(PirateTowerVfx::showAdmiralStatGain); }
    private int chestRoundProgress(int round) {
        int placed = placedRound();
        int skip = chestRoundsReduced;
        if (!CombatRuntime.enabled()) return Math.max(0, round - placed) + skip;
        return (int) CombatRuntime.decide(CombatRule.PIRATE_ROUNDS,
                () -> Math.max(0, round - placed) + skip, round, placed, skip);
    }
    private void advanceChestTimer(PlayerLane lane, int rounds) { advanceChestTimer(lane, rounds, currentRound()); }
    void advanceChestTimer(PlayerLane lane, int rounds, int round) { if (!PirateTowers.isChest(type()) || rounds <= 0 || chestReady || chestCashedOut || !lane.towers().contains(this)) return; chestRoundsReduced += rounds; if (chestRoundProgress(round) >= abilityInt("rounds", 5)) { chestReady = true; cashOutChest(lane, round); } }
    private double economyHealthBonus() {
        if (!PirateTowers.isHelmsman(type())) return 0;
        long spent = PirateTowers.matches(type(), PirateTowers.GUIDE)
                ? PirateStates.emeraldSpent(ownerPlayer()) : PirateStates.diamondSpent(ownerPlayer());
        double gain = PirateTowers.matches(type(), PirateTowers.HELMSMAN) ? 2
                : PirateTowers.matches(type(), PirateTowers.FIRST_NAVIGATOR) ? 5 : 3;
        return PirateCombat.spend(spent, ability("spendStep", 100), ability("healthPerStep", gain));
    }

    private double economyDamageBonus() {
        if (!PirateTowers.isHelmsman(type()) || PirateTowers.matches(type(), PirateTowers.GUIDE)) return 0;
        double fallback = PirateTowers.matches(type(), PirateTowers.HELMSMAN) ? 100 : 75;
        return PirateCombat.spend(PirateStates.diamondSpent(ownerPlayer()),
                ability("spendStep", fallback), ability("damagePerStep", .5));
    }

    private boolean isSelectedAnchorFor(PlayerLane lane, Tower recipient) { return lane.towers().stream().filter(PirateTower.class::isInstance).map(PirateTower.class::cast).filter(anchor -> PirateTowers.isAnchor(anchor.type()) && anchor.teamId() == teamId() && distanceSquared(anchor, recipient) <= anchor.ability("radius", 2) * anchor.ability("radius", 2)).sorted((left, right) -> Double.compare(right.ability("damageReduction", 0) + right.anchorBonus, left.ability("damageReduction", 0) + left.anchorBonus)).limit(abilityInt("maxStacks", 2)).anyMatch(anchor -> anchor == this); }
    private net.minecraft.resources.Identifier anchorGuardSource() { GridPosition origin = originalPosition(); return net.minecraft.resources.Identifier.fromNamespaceAndPath("semion-td", "pirate/anchor/" + ownerPlayer() + "/" + origin.x() + "_" + origin.y() + "_" + origin.z()); }
    private double ability(String key, double fallback) { return TowerBalanceRuntime.ability(type().id(), key, fallback); }
    private int abilityInt(String key, int fallback) { return TowerBalanceRuntime.abilityInt(type().id(), key, fallback); }
    private int abilityTicks(String key, int fallback) { return TowerBalanceRuntime.abilityTicks(type().id(), key, fallback); }
    private static double ability(TowerType type, String key, double fallback) { return TowerBalanceRuntime.ability(type.id(), key, fallback); }
    private static int abilityInt(TowerType type, String key, int fallback) { return TowerBalanceRuntime.abilityInt(type.id(), key, fallback); }
}
