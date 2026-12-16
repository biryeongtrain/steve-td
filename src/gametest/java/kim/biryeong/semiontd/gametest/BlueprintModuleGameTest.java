package kim.biryeong.semiontd.gametest;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import kim.biryeong.semiontd.config.AttackKind;
import kim.biryeong.semiontd.effect.TimedEffectType;
import kim.biryeong.semiontd.entity.SemionEntityTypes;
import kim.biryeong.semiontd.entity.boss.BossMonster;
import kim.biryeong.semiontd.entity.monster.DamageType;
import kim.biryeong.semiontd.entity.monster.Monster;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.game.TeamLaneGroup;
import kim.biryeong.semiontd.map.LaneRegionLayout;
import kim.biryeong.semiontd.tower.ProductionTowerCatalog;
import kim.biryeong.semiontd.tower.blueprint.Blueprint;
import kim.biryeong.semiontd.tower.blueprint.BlueprintModule;
import kim.biryeong.semiontd.tower.blueprint.BlueprintPricing;
import kim.biryeong.semiontd.tower.blueprint.BlueprintStates;
import kim.biryeong.semiontd.tower.blueprint.BlueprintStats;
import kim.biryeong.semiontd.tower.blueprint.BlueprintTargetPriority;
import kim.biryeong.semiontd.tower.blueprint.BlueprintTower;
import kim.biryeong.semiontd.tower.blueprint.BlueprintVisuals;
import kim.biryeong.semiontd.tower.succubus.SuccubusDreams;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import xyz.nucleoid.map_templates.BlockBounds;

public final class BlueprintModuleGameTest {
    @GameTest
    public void blueprintExecuteSlayerAndCritKeepDamageOrderAndEntityRandomStream(GameTestHelper context) {
        UUID owner = UUID.nameUUIDFromBytes("blueprint-random".getBytes(StandardCharsets.UTF_8));
        PlayerLane lane = testLane(context, owner);
        TeamLaneGroup group = new TeamLaneGroup(TeamId.RED, BossMonster.defaultBoss(TeamId.RED));
        group.addLane(lane);
        try {
            fillFloor(context);
            BlueprintTower tower = blueprint(context, lane, "마무리", Map.of(
                    BlueprintModule.EXECUTE, 1, BlueprintModule.BOSS_SLAYER, 1,
                    BlueprintModule.CRIT, 1, BlueprintModule.POISON, 1), 3, 3);
            BlueprintTower control = blueprint(context, lane, "반격", Map.of(
                    BlueprintModule.STUN, 1, BlueprintModule.KNOCKBACK, 1), 2, 3);
            var source = (SemionTowerEntity) context.getLevel().getEntity(tower.entityId().orElseThrow());
            var other = (SemionTowerEntity) context.getLevel().getEntity(control.entityId().orElseThrow());
            Monster boss = spawnMonster(context, lane, "boss_finish", position(context, 4, 1, 3));
            boss.damage(999, DamageType.TRUE);
            var target = entity(context, boss);
            double expected = 37.25 * (1 + BlueprintModule.EXECUTE.value("damageBonus", 1));
            expected *= 1 + BlueprintModule.BOSS_SLAYER.value("bossBonus", 1);
            var rng = source.getRandom();
            long seed = 26339L;
            rng.setSeed(seed);
            double[] draws = new double[128];
            for (int i = 0; i < draws.length; i++) draws[i] = rng.nextDouble();
            long next = rng.nextLong();
            rng.setSeed(seed);
            for (double draw : draws) {
                double value = draw < BlueprintModule.CRIT.value("chance", 1)
                        ? expected * BlueprintModule.CRIT.value("multiplier", 1) : expected;
                require(tower.modifyOutgoingDamage(source, target, 37.25) == value,
                        "Execute, boss slayer and critical damage changed order.");
            }
            require(rng.nextLong() == next, "Each critical hit check must consume exactly one entity draw.");
            other.getRandom().setSeed(seed);
            long first = other.getRandom().nextLong();
            other.getRandom().setSeed(seed);
            require(control.modifyOutgoingDamage(other, target, 37.25) == 37.25
                    && other.getRandom().nextLong() == first, "Disabled critical hits must not consume a draw.");
            tower.onAttackResolved(source, target, 10, 10, 10, false);
            control.onAttackResolved(other, target, 10, 10, 10, false);
            context.succeed();
        } finally {
            BlueprintStates.clear(owner);
            group.closeRuntime();
        }
    }

    @GameTest
    public void minimalismRepeatsNativeHitsWithoutChargingAgainAndReselectsDeadTargets(GameTestHelper context) {
        UUID owner = UUID.randomUUID();
        PlayerLane lane = testLane(context, owner);
        TeamLaneGroup group = new TeamLaneGroup(TeamId.RED, BossMonster.defaultBoss(TeamId.RED));
        group.addLane(lane);
        try {
            fillFloor(context);
            lane.assignAugmentSnapshot(blueprintSnapshot("job_blueprint_s", "job_blueprint_g2"));
            BlueprintTower tower = blueprint(context, lane, "간결", Map.of(BlueprintModule.FRENZY, 3, BlueprintModule.FOCUS, 3), 3, 3);
            BlueprintTower donor = blueprint(context, lane, "방호 원본", Map.of(BlueprintModule.ARMOR, 3), 2, 3);
            tower.onWaveStarted(lane, 5);
            SemionTowerEntity source = (SemionTowerEntity) context.getLevel().getEntity(tower.entityId().orElseThrow());
            Monster target = spawnMonster(context, lane, "minimalism-primary", position(context, 4, 1, 3));
            SemionMonsterEntity enemy = entity(context, target);
            for (int i = 0; i < 2; i++) attack(source, enemy);
            require(tower.runtimeDetailLines().contains("미니멀리즘 2/3"), "Two normal hits must charge twice.");
            double before = target.health();
            attack(source, enemy);
            require(before - target.health() > 100, "Third hit must include the native focus-enhanced repeat.");
            require(tower.runtimeDetailLines().contains("미니멀리즘 0/3"), "The repeat must not charge minimalism.");
            require(tower.runtimeDetailLines().stream().anyMatch(line -> line.startsWith("광란 3/")), "Only three native frenzy charges.");
            require(tower.runtimeDetailLines().stream().anyMatch(line -> line.startsWith("집중 사격 2/")), "The repeat must not charge focus.");
            require(Math.abs(tower.modifyIncomingDamage(source, null, 100) - 100 *
                    (1 - BlueprintModule.ARMOR.value("reduction", 2))) < 1e-6, "Copied third module is active without disqualifying minimalism.");

            attack(source, enemy);
            attack(source, enemy);
            Monster replacement = spawnMonster(context, lane, "minimalism-replacement", position(context, 5, 1, 3));
            target.damage(target.health() - 1, DamageType.TRUE);
            attack(source, enemy);
            require(replacement.health() < 1000, "A lethal third hit must immediately reselect an in-range enemy.");
            require(tower.runtimeDetailLines().contains("미니멀리즘 0/3"), "Retargeted repeats must not recurse.");
            kim.biryeong.semiontd.augment.AugmentCombat.additionalAttack(source, entity(context, replacement), 1);
            require(tower.runtimeDetailLines().contains("미니멀리즘 0/3"), "Other augments' extra attacks cannot charge minimalism.");
            source.recordAttack(entity(context, replacement), 0, 0, 0, false);
            require(tower.runtimeDetailLines().contains("미니멀리즘 0/3"), "Zero damage must not charge.");
            lane.removeTower(donor);
            require(tower.runtimeDetailLines().stream().anyMatch(line -> line.startsWith("합체:")), "Copied module survives donor removal this wave.");
            tower.resetForRound(lane);
            require(tower.runtimeDetailLines().stream().noneMatch(line -> line.startsWith("합체:")), "Round end removes the copied module.");
            require(tower.runtimeDetailLines().contains("미니멀리즘 0/3"), "Round end clears charges.");
            context.succeed();
        } finally {
            BlueprintStates.clear(owner);
            group.closeRuntime();
        }
    }

    @GameTest
    public void fusionUsesOriginalModulesAndStablePriorityWithoutChangingDesigns(GameTestHelper context) {
        UUID owner = UUID.randomUUID();
        PlayerLane lane = testLane(context, owner);
        TeamLaneGroup group = new TeamLaneGroup(TeamId.RED, BossMonster.defaultBoss(TeamId.RED));
        group.addLane(lane);
        try {
            fillFloor(context);
            lane.assignAugmentSnapshot(blueprintSnapshot("job_blueprint_s", "job_blueprint_g2"));
            BlueprintTower receiver = blueprint(context, lane, "수신", Map.of(BlueprintModule.SLOW, 1,
                    BlueprintModule.POISON, 1, BlueprintModule.LIFESTEAL, 1, BlueprintModule.MULTISHOT, 1), 3, 3);
            var ordered = new java.util.LinkedHashMap<BlueprintModule, Integer>();
            ordered.put(BlueprintModule.ARMOR, 3);
            ordered.put(BlueprintModule.SPLASH, 3);
            BlueprintTower first = blueprint(context, lane, "첫 원본", ordered, 4, 3);
            BlueprintTower second = blueprint(context, lane, "두 번째", Map.of(BlueprintModule.CHAIN, 3), 2, 3);
            BlueprintTower near = blueprint(context, lane, "낮은 단계", Map.of(BlueprintModule.LINE, 2), 3, 4);
            BlueprintStats original = receiver.blueprintStats();
            receiver.onWaveStarted(lane, 5);
            require(receiver.runtimeDetailLines().contains("합체: " + BlueprintModule.ARMOR.displayName() + " 2단계 · 첫 원본"),
                    "Original level, distance, placement order and module insertion order must break ties in that order.");
            require(receiver.blueprintStats().equals(original),
                    "Runtime copies cannot mutate the account design.");
            require(first.blueprintStats().level(BlueprintModule.ARMOR) == 3, "Donor retains original level.");
            require(receiver.runtimeDetailLines().stream().noneMatch(line -> line.startsWith("미니멀리즘")), "Four original modules are ineligible.");
            SemionTowerEntity source = (SemionTowerEntity) context.getLevel().getEntity(receiver.entityId().orElseThrow());
            require(receiver.modifyIncomingDamage(source, null, 100) < 100, "A fifth effective module must work.");
            lane.removeTower(first);
            lane.removeTower(second);
            lane.removeTower(near);
            // The relay has only an unsupported original module; its copied armor must not be a donor.
            BlueprintTower relay = blueprint(context, lane, "중계", Map.of(BlueprintModule.REGEN, 1), 4, 3);
            relay.onWaveStarted(lane, 5);
            receiver.onWaveStarted(lane, 6);
            require(receiver.runtimeDetailLines().stream().noneMatch(line -> line.startsWith("합체:")), "Copied modules cannot be copied again.");
            BlueprintTower boundary = blueprint(context, lane, "경계", Map.of(BlueprintModule.ARMOR, 3), 7, 3);
            receiver.onWaveStarted(lane, 7);
            require(receiver.runtimeDetailLines().stream().anyMatch(line -> line.endsWith("· 경계")), "Exactly four horizontal blocks is included.");
            boundary.moveToFinalDefense(lane, position(context, 7, 1, 4));
            receiver.onWaveStarted(lane, 8);
            require(receiver.runtimeDetailLines().stream().noneMatch(line -> line.startsWith("합체:")), "Beyond four horizontal blocks is excluded.");
            boundary.moveToFinalDefense(lane, position(context, 7, 1, 3));
            boundary.markTemporaryCopy(UUID.randomUUID());
            receiver.onWaveStarted(lane, 9);
            require(receiver.runtimeDetailLines().stream().noneMatch(line -> line.startsWith("합체:")), "Temporary donors are excluded.");
            context.succeed();
        } finally {
            BlueprintStates.clear(owner);
            group.closeRuntime();
        }
    }

    private static kim.biryeong.semiontd.augment.AugmentSnapshot blueprintSnapshot(String... cards) {
        return new kim.biryeong.semiontd.augment.AugmentSnapshot(kim.biryeong.semiontd.augment.AugmentConfig.defaults(),
                java.util.Arrays.stream(cards).map(id -> new kim.biryeong.semiontd.augment.PlayerAugmentState.Selection(5,
                        kim.biryeong.semiontd.augment.AugmentCatalog.find(id).orElseThrow().rarity(), id,
                        kim.biryeong.semiontd.augment.PlayerAugmentState.Outcome.SELECTED, null,
                        kim.biryeong.semiontd.augment.AugmentChoice.none())).toList());
    }

    @GameTest
    public void minimalismRepeatsSplashMultishotAndCopiedChainWithoutRecursion(GameTestHelper context) {
        UUID owner = UUID.randomUUID();
        PlayerLane lane = testLane(context, owner);
        TeamLaneGroup group = new TeamLaneGroup(TeamId.RED, BossMonster.defaultBoss(TeamId.RED));
        group.addLane(lane);
        try {
            fillFloor(context);
            lane.assignAugmentSnapshot(blueprintSnapshot("job_blueprint_s", "job_blueprint_g2"));
            BlueprintTower tower = blueprint(context, lane, "광역 연타", Map.of(BlueprintModule.MULTISHOT, 1, BlueprintModule.SPLASH, 1), 3, 3);
            blueprint(context, lane, "연쇄 원본", Map.of(BlueprintModule.CHAIN, 3), 2, 3);
            tower.onWaveStarted(lane, 5);
            require(tower.runtimeDetailLines().stream().anyMatch(line -> line.contains(BlueprintModule.CHAIN.displayName() + " 2단계")), "Copy chain at level two.");
            SemionTowerEntity source = (SemionTowerEntity) context.getLevel().getEntity(tower.entityId().orElseThrow());
            Monster primary = spawnMonster(context, lane, "combo-primary", position(context, 4, 1, 3), 10000);
            Monster secondary = spawnMonster(context, lane, "combo-secondary", position(context, 4, 1, 4), 10000);
            Monster third = spawnMonster(context, lane, "combo-third", position(context, 4, 1, 5), 10000);
            attack(source, entity(context, primary));
            double primaryHit = 10000 - primary.health();
            double secondaryHit = 10000 - secondary.health();
            double thirdHit = 10000 - third.health();
            require(primaryHit > 0 && secondaryHit > 0 && thirdHit > 0, "Native and copied area packages must hit all three targets.");
            attack(source, entity(context, primary));
            double p = primary.health(), s = secondary.health(), t = third.health();
            attack(source, entity(context, primary));
            require(Math.abs(p - primary.health() - 2 * primaryHit) < 1e-6
                            && Math.abs(s - secondary.health() - 2 * secondaryHit) < 1e-6
                            && Math.abs(t - third.health() - 2 * thirdHit) < 1e-6,
                    "The third hit repeats the complete area package exactly once, not per secondary hit.");
            require(tower.runtimeDetailLines().contains("미니멀리즘 0/3"), "Area hits do not charge another repeat.");
            lane.removeTower(tower);
            BlueprintTower complex = blueprint(context, lane, "다섯 모듈", Map.of(BlueprintModule.MULTISHOT, 1,
                    BlueprintModule.SPLASH, 1, BlueprintModule.LINE, 1, BlueprintModule.SLOW, 1), 3, 3);
            complex.onWaveStarted(lane, 6);
            SemionTowerEntity complexSource = (SemionTowerEntity) context.getLevel().getEntity(complex.entityId().orElseThrow());
            require(complex.runtimeDetailLines().stream().anyMatch(line -> line.contains(BlueprintModule.CHAIN.displayName() + " 2단계")), "Four native modules can gain a fifth offensive module.");
            p = primary.health(); s = secondary.health(); t = third.health();
            for (int i = 0; i < 3; i++) attack(complexSource, entity(context, primary));
            require(primary.health() < p && secondary.health() < s && third.health() < t,
                    "Five-module combat must resolve for every target without recursive extra attacks.");
            require(complex.runtimeDetailLines().stream().noneMatch(line -> line.startsWith("미니멀리즘")), "Four original modules cannot trigger minimalism.");
            context.succeed();
        } finally {
            BlueprintStates.clear(owner);
            group.closeRuntime();
        }
    }

    private static BlueprintTower blueprint(GameTestHelper context, PlayerLane lane, String name,
                                            Map<BlueprintModule, Integer> modules, int x, int z) {
        var creation = BlueprintStates.create(lane.ownerPlayer(), name,
                new BlueprintStats(300, 50, 20, 6, 25, DamageType.TRUE).withModules(modules, BlueprintTargetPriority.FIRST),
                BlueprintVisuals.options().getFirst().sourceTowerId());
        require(creation.success(), creation.message());
        BlueprintTower tower = (BlueprintTower) ProductionTowerCatalog.find(creation.blueprint().towerId()).orElseThrow()
                .create(lane.ownerPlayer(), lane.teamId(), lane.laneId(), position(context, x, 1, z));
        lane.addTower(tower);
        ((SemionTowerEntity) context.getLevel().getEntity(tower.entityId().orElseThrow())).setNoAi(true);
        return tower;
    }

    private static void attack(SemionTowerEntity source, SemionMonsterEntity target) {
        double damage = source.attackDamageAmount(target);
        var result = source.runtimeTower().damageBasicAttackTargetResult(source, target, damage);
        source.recordAttack(target, damage, result.outgoingDamage(), result.dealtDamage(), result.killed());
    }

    /**
     * 설계도 모듈: 대상 우선도(낮은 체력), 다중 사격(가까운 적 둘에게 60%), 맞은 적 둔화·취약, 방호(받는 피해 감소),
     * 처형(체력 낮은 적 피해 증가)이 실제 전투 훅에서 돌고, 모듈을 붙이면 값이 오릅니다.
     */
    @GameTest
    public void modulesApplyThroughTheCombatHooks(GameTestHelper context) {
        UUID owner = UUID.nameUUIDFromBytes("blueprint-modules".getBytes(StandardCharsets.UTF_8));
        PlayerLane lane = testLane(context, owner);
        TeamLaneGroup group = new TeamLaneGroup(TeamId.RED, BossMonster.defaultBoss(TeamId.RED));
        group.addLane(lane);
        try {
            fillFloor(context);
            BlueprintStats plain = new BlueprintStats(300.0, 50.0, 20, 6.0, 25, DamageType.PHYSICAL);
            BlueprintStats armed = plain.withModules(Map.of(
                    BlueprintModule.MULTISHOT, 2,
                    BlueprintModule.SLOW, 1,
                    BlueprintModule.VULNERABILITY, 1,
                    BlueprintModule.ARMOR, 3
            ), BlueprintTargetPriority.WEAKEST);
            require(BlueprintPricing.price(armed) > BlueprintPricing.price(plain), "Modules must raise the price.");
            require(BlueprintPricing.validate(armed.withModules(Map.of(BlueprintModule.CRIT, 4), BlueprintTargetPriority.FIRST)).isPresent(),
                    "A module level above the cap must be rejected.");

            String visual = BlueprintVisuals.options().getFirst().sourceTowerId();
            var creation = BlueprintStates.create(owner, "시험", armed, visual);
            require(creation.success(), "Blueprint creation must succeed: " + creation.message());
            Blueprint blueprint = creation.blueprint();
            BlueprintTower tower = (BlueprintTower) ProductionTowerCatalog.find(blueprint.towerId()).orElseThrow()
                    .create(owner, TeamId.RED, 1, position(context, 3, 1, 3));
            lane.addTower(tower);
            SemionTowerEntity towerEntity = (SemionTowerEntity) context.getLevel().getEntity(tower.entityId().getAsInt());

            Monster primary = spawnMonster(context, lane, "bp-primary", position(context, 4, 1, 3));
            Monster wounded = spawnMonster(context, lane, "bp-wounded", position(context, 4, 1, 4));
            Monster third = spawnMonster(context, lane, "bp-third", position(context, 3, 1, 5));
            wounded.damage(400.0, DamageType.TRUE);
            SemionMonsterEntity primaryEntity = entity(context, primary);
            SemionMonsterEntity woundedEntity = entity(context, wounded);
            SemionMonsterEntity thirdEntity = entity(context, third);

            require(tower.selectAttackTarget(towerEntity, List.of(primaryEntity, woundedEntity, thirdEntity))
                            .orElse(null) == woundedEntity,
                    "The weakest-first priority must pick the most wounded enemy.");

            double woundedBefore = wounded.health();
            double thirdBefore = third.health();
            tower.onAttackResolved(towerEntity, primaryEntity, 50.0, 50.0, 50.0, false);
            require(wounded.health() < woundedBefore && third.health() < thirdBefore,
                    "Multishot 2 must also hit the two other enemies in range.");
            require(primaryEntity.activeTimedEffectMagnitude(TimedEffectType.MONSTER_MOVE_SPEED_REDUCTION) > 0.0,
                    "Slow must land on the struck enemy.");
            require(primaryEntity.activeTimedEffectMagnitude(TimedEffectType.MONSTER_TOWER_DAMAGE_TAKEN_BONUS) > 0.0,
                    "Vulnerability must land on the struck enemy.");

            double expectedArmor = 1.0 - BlueprintModule.ARMOR.value("reduction", 3);
            require(Math.abs(tower.modifyIncomingDamage(towerEntity, null, 100.0) - 100.0 * expectedArmor) < 1.0e-6,
                    "Armor 3 must cut incoming damage by its reduction.");
            context.succeed();
        } finally {
            BlueprintStates.clear(owner);
            group.closeRuntime();
        }
    }

    /** 처형: 체력이 문턱 아래인 적에게만 피해가 늘어납니다. */
    @GameTest
    public void executeOnlyBoostsDamageAgainstLowHealthTargets(GameTestHelper context) {
        UUID owner = UUID.nameUUIDFromBytes("blueprint-execute".getBytes(StandardCharsets.UTF_8));
        PlayerLane lane = testLane(context, owner);
        TeamLaneGroup group = new TeamLaneGroup(TeamId.RED, BossMonster.defaultBoss(TeamId.RED));
        group.addLane(lane);
        try {
            fillFloor(context);
            BlueprintStats stats = new BlueprintStats(300.0, 50.0, 20, 6.0, 25, DamageType.PHYSICAL)
                    .withModules(Map.of(BlueprintModule.EXECUTE, 1), BlueprintTargetPriority.FIRST);
            var creation = BlueprintStates.create(owner, "처형", stats, BlueprintVisuals.options().getFirst().sourceTowerId());
            require(creation.success(), creation.message());
            BlueprintTower tower = (BlueprintTower) ProductionTowerCatalog.find(creation.blueprint().towerId()).orElseThrow()
                    .create(owner, TeamId.RED, 1, position(context, 3, 1, 3));
            lane.addTower(tower);
            SemionTowerEntity towerEntity = (SemionTowerEntity) context.getLevel().getEntity(tower.entityId().getAsInt());
            Monster healthy = spawnMonster(context, lane, "bp-healthy", position(context, 4, 1, 3));
            Monster dying = spawnMonster(context, lane, "bp-dying", position(context, 4, 1, 4));
            dying.damage(850.0, DamageType.TRUE);

            double bonus = 1.0 + BlueprintModule.EXECUTE.value("damageBonus", 1);
            require(Math.abs(tower.modifyOutgoingDamage(towerEntity, entity(context, healthy), 100.0) - 100.0) < 1.0e-6,
                    "A healthy enemy must take normal damage.");
            require(Math.abs(tower.modifyOutgoingDamage(towerEntity, entity(context, dying), 100.0) - 100.0 * bonus) < 1.0e-6,
                    "An enemy below the threshold must take execute damage.");
            context.succeed();
        } finally {
            BlueprintStates.clear(owner);
            group.closeRuntime();
        }
    }

    /**
     * 모듈 겹치기: 다중 사격 화살도 광역이 터지고, 처치 폭발은 죽은 적 자리에서 주변 적을 칩니다.
     * C는 첫 대상 A의 광역 반경 밖이고 다중 사격 대상도 아니지만, 다중 사격으로 맞은 B의 광역에 맞아야 합니다.
     */
    @GameTest
    public void multishotArrowsSplashAndKillsExplode(GameTestHelper context) {
        UUID owner = UUID.nameUUIDFromBytes("blueprint-combo".getBytes(StandardCharsets.UTF_8));
        PlayerLane lane = testLane(context, owner);
        TeamLaneGroup group = new TeamLaneGroup(TeamId.RED, BossMonster.defaultBoss(TeamId.RED));
        group.addLane(lane);
        try {
            fillFloor(context);
            BlueprintStats stats = new BlueprintStats(300.0, 50.0, 20, 6.0, 25, DamageType.PHYSICAL).withModules(Map.of(
                    BlueprintModule.MULTISHOT, 1,
                    BlueprintModule.SPLASH, 1,
                    BlueprintModule.KILL_EXPLOSION, 1
            ), BlueprintTargetPriority.FIRST);
            var creation = BlueprintStates.create(owner, "연계", stats, BlueprintVisuals.options().getFirst().sourceTowerId());
            require(creation.success(), creation.message());
            BlueprintTower tower = (BlueprintTower) ProductionTowerCatalog.find(creation.blueprint().towerId()).orElseThrow()
                    .create(owner, TeamId.RED, 1, position(context, 1, 1, 1));
            lane.addTower(tower);
            SemionTowerEntity towerEntity = (SemionTowerEntity) context.getLevel().getEntity(tower.entityId().getAsInt());

            Monster a = spawnMonster(context, lane, "combo-a", position(context, 4, 1, 3));
            Monster b = spawnMonster(context, lane, "combo-b", position(context, 4, 1, 5));
            Monster c = spawnMonster(context, lane, "combo-c", position(context, 5, 1, 6));
            double cBefore = c.health();
            tower.onAttackResolved(towerEntity, entity(context, a), 50.0, 50.0, 50.0, false);
            require(b.health() < 1_000.0, "Multishot must hit the nearest other enemy.");
            require(c.health() < cBefore, "The multishot arrow must splash onto the enemy next to its target.");

            Monster corpse = spawnMonster(context, lane, "combo-corpse", position(context, 2, 1, 6));
            Monster bystander = spawnMonster(context, lane, "combo-bystander", position(context, 2, 1, 7));
            double bystanderBefore = bystander.health();
            tower.onKill(towerEntity, entity(context, corpse), 100.0);
            require(bystander.health() < bystanderBefore, "A killed enemy must explode onto the enemy beside it.");
            context.succeed();
        } finally {
            BlueprintStates.clear(owner);
            group.closeRuntime();
        }
    }

    /**
     * 직선 관통은 타워-대상 방향 뒤쪽 적까지 맞히고, 한 플레이어의 둔화는 설계도가 달라도 같은 적에게 겹쳐 쌓이지 않습니다.
     */
    @GameTest
    public void lineHitsEnemiesBehindTheTargetAndOwnDebuffsDoNotStack(GameTestHelper context) {
        UUID owner = UUID.nameUUIDFromBytes("blueprint-line".getBytes(StandardCharsets.UTF_8));
        PlayerLane lane = testLane(context, owner);
        TeamLaneGroup group = new TeamLaneGroup(TeamId.RED, BossMonster.defaultBoss(TeamId.RED));
        group.addLane(lane);
        try {
            fillFloor(context);
            String visual = BlueprintVisuals.options().getFirst().sourceTowerId();
            BlueprintStats lineStats = new BlueprintStats(300.0, 50.0, 20, 6.0, 25, DamageType.PHYSICAL)
                    .withModules(Map.of(BlueprintModule.LINE, 1, BlueprintModule.SLOW, 1), BlueprintTargetPriority.FIRST);
            var first = BlueprintStates.create(owner, "직선", lineStats, visual);
            var second = BlueprintStates.create(owner, "둔화", new BlueprintStats(200.0, 20.0, 20, 6.0, 25, DamageType.PHYSICAL)
                    .withModules(Map.of(BlueprintModule.SLOW, 1), BlueprintTargetPriority.FIRST), visual);
            require(first.success() && second.success(), "Both blueprints must be created.");
            BlueprintTower lineTower = (BlueprintTower) ProductionTowerCatalog.find(first.blueprint().towerId()).orElseThrow()
                    .create(owner, TeamId.RED, 1, position(context, 1, 1, 3));
            BlueprintTower slowTower = (BlueprintTower) ProductionTowerCatalog.find(second.blueprint().towerId()).orElseThrow()
                    .create(owner, TeamId.RED, 1, position(context, 1, 1, 5));
            lane.addTower(lineTower);
            lane.addTower(slowTower);
            SemionTowerEntity lineEntity = (SemionTowerEntity) context.getLevel().getEntity(lineTower.entityId().getAsInt());
            SemionTowerEntity slowEntity = (SemionTowerEntity) context.getLevel().getEntity(slowTower.entityId().getAsInt());

            Monster front = spawnMonster(context, lane, "line-front", position(context, 3, 1, 3));
            Monster behind = spawnMonster(context, lane, "line-behind", position(context, 5, 1, 3));
            Monster aside = spawnMonster(context, lane, "line-aside", position(context, 3, 1, 6));
            double behindBefore = behind.health();
            double asideBefore = aside.health();
            lineTower.onAttackResolved(lineEntity, entity(context, front), 50.0, 50.0, 50.0, false);
            require(behind.health() < behindBefore, "The line must hit the enemy behind the target.");
            require(aside.health() == asideBefore, "An enemy off the line must not be hit.");

            double oneSlow = entity(context, front).activeTimedEffectMagnitude(TimedEffectType.MONSTER_MOVE_SPEED_REDUCTION);
            slowTower.onAttackResolved(slowEntity, entity(context, front), 20.0, 20.0, 20.0, false);
            double afterSecond = entity(context, front).activeTimedEffectMagnitude(TimedEffectType.MONSTER_MOVE_SPEED_REDUCTION);
            require(oneSlow > 0.0 && Math.abs(afterSecond - oneSlow) < 1.0e-9,
                    "One player's slows must not stack across their blueprints: " + oneSlow + " -> " + afterSecond);
            context.succeed();
        } finally {
            BlueprintStates.clear(owner);
            group.closeRuntime();
        }
    }

    /**
     * 새 모듈 묶음: 집중 사격은 같은 적을 이어 때릴수록 피해가, 광란은 공격할수록 공격 속도가 오르고, 도발은 어그로를,
     * 보스 사냥은 보스에게 피해를 올리며, 넉백은 적을 레인 뒤로 밀고, 소환은 하수인을 불렀다가 라운드가 끝나면 치웁니다.
     */
    @GameTest
    public void focusFrenzyTauntBossKnockbackAndSummonWork(GameTestHelper context) {
        UUID owner = UUID.nameUUIDFromBytes("blueprint-more".getBytes(StandardCharsets.UTF_8));
        PlayerLane lane = testLane(context, owner);
        TeamLaneGroup group = new TeamLaneGroup(TeamId.RED, BossMonster.defaultBoss(TeamId.RED));
        group.addLane(lane);
        try {
            fillFloor(context);
            BlueprintStats stats = new BlueprintStats(300.0, 50.0, 20, 6.0, 25, DamageType.PHYSICAL).withModules(Map.of(
                    BlueprintModule.FOCUS, 1,
                    BlueprintModule.FRENZY, 1,
                    BlueprintModule.TAUNT, 1,
                    BlueprintModule.BOSS_SLAYER, 1
            ), BlueprintTargetPriority.FIRST);
            var creation = BlueprintStates.create(owner, "사냥꾼", stats, BlueprintVisuals.options().getFirst().sourceTowerId());
            require(creation.success(), creation.message());
            BlueprintTower tower = (BlueprintTower) ProductionTowerCatalog.find(creation.blueprint().towerId()).orElseThrow()
                    .create(owner, TeamId.RED, 1, position(context, 1, 1, 1));
            lane.addTower(tower);
            SemionTowerEntity towerEntity = (SemionTowerEntity) context.getLevel().getEntity(tower.entityId().getAsInt());
            require(tower.aggroPriority() > 25, "Taunt must raise the aggro priority.");

            Monster target = spawnMonster(context, lane, "more-target", position(context, 5, 1, 5));
            SemionMonsterEntity targetEntity = entity(context, target);
            double first = tower.modifyAttackDamage(towerEntity, targetEntity, 100.0);
            int intervalBefore = tower.adjustAttackInterval(20);
            tower.onAttackResolved(towerEntity, targetEntity, 1.0, 1.0, 1.0, false);
            tower.onAttackResolved(towerEntity, targetEntity, 1.0, 1.0, 1.0, false);
            tower.onAttackResolved(towerEntity, targetEntity, 1.0, 1.0, 1.0, false);
            require(tower.modifyAttackDamage(towerEntity, targetEntity, 100.0) > first,
                    "Focus must raise damage after hitting the same enemy again.");
            require(tower.adjustAttackInterval(20) < intervalBefore, "Frenzy must shorten the attack interval as hits pile up.");

            Monster boss = spawnMonster(context, lane, "boss_test", position(context, 5, 1, 6));
            double normal = tower.modifyOutgoingDamage(towerEntity, targetEntity, 100.0);
            double versusBoss = tower.modifyOutgoingDamage(towerEntity, entity(context, boss), 100.0);
            require(versusBoss > normal, "Boss slayer must add damage against a boss.");

            var layout = lane.laneLayout();
            double progressBefore = layout.progressAt(targetEntity.position());
            tower.knockBack(towerEntity, targetEntity);
            require(layout.progressAt(targetEntity.position()) < progressBefore, "Knockback must push the enemy back along the lane.");

            BlueprintStats summonStats = new BlueprintStats(300.0, 20.0, 20, 6.0, 25, DamageType.PHYSICAL)
                    .withModules(Map.of(BlueprintModule.SUMMON, 1), BlueprintTargetPriority.FIRST);
            var summoner = BlueprintStates.create(owner, "소환사", summonStats, BlueprintVisuals.options().getFirst().sourceTowerId());
            require(summoner.success(), summoner.message());
            BlueprintTower summonTower = (BlueprintTower) ProductionTowerCatalog.find(summoner.blueprint().towerId()).orElseThrow()
                    .create(owner, TeamId.RED, 1, position(context, 2, 1, 2));
            lane.addTower(summonTower);
            for (int tick = 0; tick < 240; tick++) {
                summonTower.tick(lane);
            }
            require(summonTower.runtimeDetailLines().contains("하수인 1기"), "Summon must call a minion: " + summonTower.runtimeDetailLines());
            summonTower.resetForRound(lane);
            require(summonTower.runtimeDetailLines().contains("하수인 0기"), "Minions must be dismissed when the round resets.");
            context.succeed();
        } finally {
            BlueprintStates.clear(owner);
            group.closeRuntime();
        }
    }

    /** The world clock must expire minions even while their summoner cannot execute abilities. */
    @GameTest(maxTicks = 320)
    public void reviewMinionLifetimeContinuesAfterSummonerDeath(GameTestHelper context) {
        UUID owner = UUID.nameUUIDFromBytes("review-blueprint-dead-summoner".getBytes(StandardCharsets.UTF_8));
        PlayerLane lane = testLane(context, owner);
        TeamLaneGroup group = new TeamLaneGroup(TeamId.RED, BossMonster.defaultBoss(TeamId.RED));
        group.addLane(lane);
        Runnable cleanup = () -> {
            SuccubusDreams.clearPlayer(owner);
            BlueprintStates.clear(owner);
            group.closeRuntime();
        };
        try {
            fillFloor(context);
            BlueprintStats stats = new BlueprintStats(300, 0, 20, 6, 25, DamageType.PHYSICAL)
                    .withModules(Map.of(BlueprintModule.SUMMON, 3), BlueprintTargetPriority.FIRST);
            var creation = BlueprintStates.create(owner, "수명 검수", stats, BlueprintVisuals.options().getFirst().sourceTowerId());
            require(creation.success(), creation.message());
            BlueprintTower tower = (BlueprintTower) ProductionTowerCatalog.find(creation.blueprint().towerId()).orElseThrow()
                    .create(owner, TeamId.RED, 1, position(context, 2, 1, 2));
            lane.addTower(tower);
            BlueprintTower sleeper = (BlueprintTower) ProductionTowerCatalog.find(creation.blueprint().towerId()).orElseThrow()
                    .create(owner, TeamId.RED, 1, position(context, 5, 1, 2));
            lane.addTower(sleeper);
            for (int tick = 0; tick < 240; tick++) {
                tower.tick(lane);
                sleeper.tick(lane);
            }
            require(tower.runtimeDetailLines().contains("하수인 1기"), "Probe must spawn a minion first.");
            require(sleeper.runtimeDetailLines().contains("하수인 1기"), "Sleeping source must start with a minion.");
            require(SuccubusDreams.add(sleeper, lane, tower, 100), "Apply sleep through the actual dream path.");
            require(SuccubusDreams.isAsleep(sleeper), "Source must be sleeping.");
            tower.syncHealth(0);
            tower.notifyDeath(lane);
            long spawnedAt = context.getLevel().getGameTime();
            context.onEachTick(() -> {
                try {
                    long elapsed = context.getLevel().getGameTime() - spawnedAt;
                    tower.tick(lane);
                    sleeper.tick(lane);
                    if (elapsed < 300) {
                        require(tower.runtimeDetailLines().contains("하수인 1기"), "Death must neither dismiss nor renew a minion.");
                        require(sleeper.runtimeDetailLines().contains("하수인 1기"), "Sleep must prevent new summons without dismissing the old one.");
                        return;
                    }
                    require(tower.runtimeDetailLines().contains("하수인 0기"), "Dead source minion must expire at 300 ticks.");
                    require(sleeper.runtimeDetailLines().contains("하수인 0기"), "Sleeping source minion must expire at 300 ticks.");
                    tower.syncHealth(tower.currentMaxHealth());
                    for (int tick = 0; tick < 240; tick++) tower.tick(lane);
                    require(tower.runtimeDetailLines().contains("하수인 1기"), "Revived source may summon again.");
                    tower.onRemoved(lane);
                    require(tower.runtimeDetailLines().contains("하수인 0기"), "Permanent removal must dismiss living minions.");
                    cleanup.run();
                    context.succeed();
                } catch (RuntimeException | Error failure) {
                    cleanup.run();
                    context.fail(net.minecraft.network.chat.Component.literal(failure.toString()));
                }
            });
        } catch (RuntimeException | Error failure) {
            cleanup.run();
            throw failure;
        }
    }

    @GameTest
    public void supportAurasRefreshWithoutStackingAndExpireWithoutTheirSource(GameTestHelper context) {
        UUID owner = UUID.nameUUIDFromBytes("blueprint-aura-refresh".getBytes(StandardCharsets.UTF_8));
        PlayerLane lane = testLane(context, owner);
        TeamLaneGroup group = new TeamLaneGroup(TeamId.RED, BossMonster.defaultBoss(TeamId.RED));
        group.addLane(lane);
        try {
            fillFloor(context);
            BlueprintStats plain = new BlueprintStats(300, 0, 20, 6, 25, DamageType.PHYSICAL);
            String visual = BlueprintVisuals.options().getFirst().sourceTowerId();
            var support = BlueprintStates.create(owner, "오라", plain.withModules(
                    Map.of(BlueprintModule.HASTE_AURA, 2, BlueprintModule.RANGE_AURA, 2),
                    BlueprintTargetPriority.FIRST), visual);
            var recipient = BlueprintStates.create(owner, "대상", plain, visual);
            BlueprintTower first = (BlueprintTower) ProductionTowerCatalog.find(support.blueprint().towerId()).orElseThrow()
                    .create(owner, TeamId.RED, 1, position(context, 2, 1, 2));
            BlueprintTower second = (BlueprintTower) ProductionTowerCatalog.find(support.blueprint().towerId()).orElseThrow()
                    .create(owner, TeamId.RED, 1, position(context, 4, 1, 2));
            BlueprintTower target = (BlueprintTower) ProductionTowerCatalog.find(recipient.blueprint().towerId()).orElseThrow()
                    .create(owner, TeamId.RED, 1, position(context, 3, 1, 2));
            lane.addTower(first);
            lane.addTower(second);
            lane.addTower(target);
            SemionTowerEntity entity = (SemionTowerEntity) context.getLevel().getEntity(target.entityId().getAsInt());
            entity.setNoAi(true);
            for (int tick = 0; tick < 200; tick++) {
                entity.aiStep();
                first.tick(lane);
                second.tick(lane);
                require(Math.abs(entity.activeTimedEffectMagnitude(TimedEffectType.TOWER_ATTACK_SPEED_BONUS)
                                - BlueprintModule.HASTE_AURA.value("attackSpeedBonus", 2)) < 1.0e-6,
                        "Haste aura must remain active without stacking at tick " + tick);
                require(Math.abs(entity.activeTimedEffectMagnitude(TimedEffectType.TOWER_FLAT_RANGE_BONUS)
                                - BlueprintModule.RANGE_AURA.value("rangeBonus", 2)) < 1.0e-6,
                        "Range aura must remain active without stacking at tick " + tick);
            }
            for (int tick = 0; tick < 81; tick++) entity.aiStep();
            require(entity.activeTimedEffectMagnitude(TimedEffectType.TOWER_ATTACK_SPEED_BONUS) == 0,
                    "Haste must expire when the source stops refreshing it.");
            require(entity.activeTimedEffectMagnitude(TimedEffectType.TOWER_FLAT_RANGE_BONUS) == 0,
                    "Range must expire when the source stops refreshing it.");
            context.succeed();
        } catch (RuntimeException | Error failure) {
            System.out.println("BLUEPRINT_AURA_REGRESSION " + failure);
            throw failure;
        } finally {
            BlueprintStates.clear(owner);
            group.closeRuntime();
        }
    }

    private static PlayerLane testLane(GameTestHelper context, UUID owner) {
        BlockPos min = context.absolutePos(new BlockPos(0, 1, 0));
        BlockPos max = context.absolutePos(new BlockPos(7, 4, 7));
        LaneRegionLayout layout = new LaneRegionLayout(
                1,
                Vec3.atCenterOf(context.absolutePos(new BlockPos(1, 2, 1))),
                List.of(Vec3.atCenterOf(context.absolutePos(new BlockPos(5, 2, 5)))),
                Vec3.atCenterOf(context.absolutePos(new BlockPos(7, 2, 7))),
                BlockBounds.of(min, max),
                List.of(position(context, 6, 1, 6))
        );
        return new PlayerLane(TeamId.RED, 1, owner, context.getLevel(), layout);
    }

    private static void fillFloor(GameTestHelper context) {
        for (int x = 0; x <= 7; x++) {
            for (int z = 0; z <= 7; z++) {
                context.setBlock(x, 1, z, Blocks.STONE);
                context.setBlock(x, 2, z, Blocks.AIR);
            }
        }
    }

    private static Monster spawnMonster(GameTestHelper context, PlayerLane lane, String id, GridPosition position) {
        return spawnMonster(context, lane, id, position, 1_000);
    }

    private static Monster spawnMonster(GameTestHelper context, PlayerLane lane, String id, GridPosition position, double health) {
        Monster monster = new Monster(id, lane.teamId(), lane.laneId(), Optional.empty(), Optional.empty(),
                health, 0.0, 1.0, AttackKind.MELEE, "minecraft:zombie", 0L);
        SemionMonsterEntity entity = new SemionMonsterEntity(SemionEntityTypes.MONSTER, context.getLevel());
        entity.configureFrom(monster, lane.laneLayout());
        entity.setNoAi(true);
        entity.setPos(position.x() + 0.5, position.y() + 1.0, position.z() + 0.5);
        context.getLevel().addFreshEntity(entity);
        monster.markMinecraftEntitySpawned(entity.getId(), entity.getX(), entity.getY(), entity.getZ());
        lane.activeMonsters().add(monster);
        return monster;
    }

    private static SemionMonsterEntity entity(GameTestHelper context, Monster monster) {
        return (SemionMonsterEntity) context.getLevel().getEntity(monster.minecraftEntityId());
    }

    private static GridPosition position(GameTestHelper context, int x, int y, int z) {
        return GridPosition.from(context.absolutePos(new BlockPos(x, y, z)));
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
