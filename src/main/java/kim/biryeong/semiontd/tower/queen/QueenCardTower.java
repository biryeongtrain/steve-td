package kim.biryeong.semiontd.tower.queen;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import kim.biryeong.semiontd.tower.adv.AdvTowers;
import kim.biryeong.semiontd.SemionTd;
import kim.biryeong.semiontd.api.SemionTdApi;
import kim.biryeong.semiontd.api.area.AreaEffectOutcome;
import kim.biryeong.semiontd.api.area.AreaVfxSpec;
import kim.biryeong.semiontd.api.area.AreaVfxStyles;
import kim.biryeong.semiontd.api.area.MonsterAreaEffectRequest;
import kim.biryeong.semiontd.api.area.TowerAreaEffectRequest;
import kim.biryeong.semiontd.api.area.TowerAreaTargetMode;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import kim.biryeong.semiontd.entity.visual.TowerEquipmentVisual;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.tower.EntityBackedTower;
import kim.biryeong.semiontd.tower.ProductionTower;
import kim.biryeong.semiontd.tower.Tower;
import kim.biryeong.semiontd.tower.TowerDataKey;
import kim.biryeong.semiontd.tower.TowerType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.DyedItemColor;

public final class QueenCardTower extends ProductionTower {
    private static final String BITE = "job_queen_adv_towers_s";
    private static final String PAPER = "job_queen_adv_towers_g2";
    private static final String MIRROR = "job_queen_adv_towers_p";
    private static final TowerDataKey<String> SUIT = TowerDataKey.of(id("queen_card_suit"), String.class);
    private static final TowerDataKey<Integer> RANK = TowerDataKey.of(id("queen_card_rank"), Integer.class);
    private final QueenBalance.Rules rules;
    private transient PlayerLane lane;
    private PokerHand pokerHand = PokerHand.HIGH_CARD;
    private double pokerBonus;
    private String lowHand = "전투 시작 전";
    private double jokerRowBonus;
    private static final TowerDataKey<Boolean> JOKER_PLACED = TowerDataKey.of(id("queen_joker_placed"), Boolean.class);
    private long lastCombatTick = Long.MIN_VALUE;
    private int heartHealCooldown;
    private boolean waveActive;
    private transient ArmorStand equipmentVisual;

    public QueenCardTower(TowerType type, UUID ownerPlayer, TeamId teamId, int laneId,
                          GridPosition originalPosition, GridPosition currentPosition) {
        super(type, ownerPlayer, teamId, laneId, originalPosition, currentPosition);
        rules = QueenBalance.rules(type);
    }

    public Optional<QueenCard> card() {
        Optional<QueenCard> original = originalCard();
        if (!mirrored()) return original;
        return original.map(card -> new QueenCard(card.suit(), 14 - card.rank()));
    }

    // Mirror is a round-local view. A card shared by overlapping hands always shows the same rank.
    private boolean mirrored() {
        if (rules != QueenBalance.Rules.ADV || isTemporaryCopy() || isJoker() || !augmentSnapshot().has(MIRROR)) {
            return false;
        }
        var choice = augmentSnapshot().choice(MIRROR);
        UUID id = logicalId();
        return id.equals(choice.primaryTargetId()) || id.equals(choice.secondaryTargetId());
    }

    public Optional<QueenCard> originalCard() {
        try {
            return getData(SUIT).map(QueenCard.Suit::valueOf)
                    .flatMap(suit -> getData(RANK).map(rank -> new QueenCard(suit, rank)));
        } catch (IllegalArgumentException ignored) {
            return Optional.empty();
        }
    }

    public boolean isJoker() {return AdvTowers.roleOf(type()).id().equals(QueenTowers.JOKER.id());}

    @Override public long sellRefundAmount() {return isJoker() ? 0 : super.sellRefundAmount();}

    @Override
    public void onPlaced(PlayerLane lane) {
        this.lane = lane;
        if (card().isEmpty()) {
            assignCard(isJoker() ? QueenCard.random() : QueenStates.state(ownerPlayer()).drawNextCard());
        }
        super.onPlaced(lane);
        if (isJoker() && !getDataOrDefault(JOKER_PLACED, false)) {
            QueenStates.state(ownerPlayer()).consumeJokerTicket();
            setData(JOKER_PLACED, true);
        }
        syncEquipmentVisual();
    }

    void assignCard(QueenCard value) {
        if (value == null) return;
        setData(SUIT, value.suit().name());
        setData(RANK, value.rank());
        syncMaxHealth(desiredMaxHealth(), true);
        if (lane != null) onStateChanged(lane);
    }

    @Override
    protected void configureEntityAfterSpawn(SemionTowerEntity entity, PlayerLane lane) {
        applyAppearance(entity);
    }

    @Override
    public void onStateChanged(PlayerLane lane) {
        super.onStateChanged(lane);
        this.lane = lane;
        runtimeEntity(lane).ifPresent(entity -> {
            applyAppearance(entity);
            equipmentVisual = TowerEquipmentVisual.sync(equipmentVisual, entity);
        });
    }

    @Override
    public void onRemoved(PlayerLane lane) {
        TowerEquipmentVisual.remove(equipmentVisual);
        equipmentVisual = null;
        super.onRemoved(lane);
    }

    @Override
    public void onWaveStarted(PlayerLane lane, int currentRound) {
        this.lane = lane;
        waveActive = true;
        heartHealCooldown = rules.heartHealIntervalTicks();
    }

    @Override
    public void resetForRound(PlayerLane lane) {
        waveActive = false;
        heartHealCooldown = 0;
        pokerHand = PokerHand.HIGH_CARD;
        pokerBonus = 0.0;
        lowHand = "전투 시작 전";
        jokerRowBonus = 0.0;
        syncMaxHealth(desiredMaxHealth(), false);
        super.resetForRound(lane);
    }

    @Override
    public void tick(PlayerLane lane) {
        this.lane = lane;
        super.tick(lane);
        syncEquipmentVisual();
        if (!waveActive || isDestroyed(lane) || originalCard().map(QueenCard::suit).orElse(null) != QueenCard.Suit.HEART) return;
        if (heartHealCooldown > 0) {heartHealCooldown--; return;}
        if (healFamily(lane)) heartHealCooldown = rules.heartHealIntervalTicks();
    }

    void applyPokerSnapshot(PokerHand hand) {
        pokerHand = hand == null ? PokerHand.HIGH_CARD : hand;
        pokerBonus = QueenBalance.handBonus(pokerHand);
        syncMaxHealth(desiredMaxHealth(), true);
        if (lane != null) onStateChanged(lane);
    }

    void applyLowSnapshot(QueenLowHand hand) {
        lowHand = hand.label();
        pokerBonus = hand.bonus();
        syncMaxHealth(desiredMaxHealth(), true);
        if (lane != null) onStateChanged(lane);
    }

    void applyJokerRowBonus(boolean present) {
        jokerRowBonus = present && augmentSnapshot().has("job_queen_towers_g2")
                ? augmentSnapshot().parameter("job_queen_towers_g2", "attackSpeedBonus", 0.4) : 0.0;
    }

    boolean recentlyActive(long gameTime) {
        return gameTime - lastCombatTick <= rules.giantAccelerationMemoryTicks();
    }

    @Override public double effectBaseMaxHealth() {return desiredMaxHealth();}
    @Override protected void refreshMaxHealthAfterTypeChange(PlayerLane lane) {syncMaxHealth(desiredMaxHealth(), false);}
    @Override public boolean supportsForcedAttackTargeting() {return true;}
    @Override public Optional<SemionMonsterEntity> selectForcedAttackTarget(
            SemionTowerEntity source, List<SemionMonsterEntity> candidates) {
        List<SemionMonsterEntity> valid = candidates.stream()
                .filter(target -> target.runtimeMonster() != null)
                .toList();
        SemionMonsterEntity current = source == null ? null : source.currentAttackTarget();
        if (valid.contains(current)
                && !QueenGiantRunner.hasRequiredVisualShrink(current.runtimeMonster(), rules)) {
            return Optional.of(current);
        }
        return valid.stream()
                .filter(target -> !QueenGiantRunner.hasRequiredVisualShrink(target.runtimeMonster(), rules))
                .min(Comparator.comparingDouble(target -> target.runtimeMonster().permanentStatScale()))
                .or(() -> valid.stream()
                        .max(Comparator.comparingDouble(target -> target.runtimeMonster().maxHealth())));
    }
    @Override public double adjustAttackRange(double baseRange) {return isJoker() ? type().range()
            : originalCard().map(value -> rules.cardRange(value.suit())).orElse(baseRange);}
    @Override public int adjustAttackInterval(int baseIntervalTicks) {
        int interval = isJoker() ? type().attackIntervalTicks()
                : originalCard().map(value -> rules.cardInterval(value.suit())).orElse(baseIntervalTicks);
        double guardBonus = 0.0;
        if (lane != null && augmentSnapshot().has("job_queen_towers_g1")) {
            double radius = augmentSnapshot().parameter("job_queen_towers_g1", "radius", 5);
            if (lane.towers().stream().anyMatch(tower -> tower instanceof QueenTower
                    && ownerPlayer().equals(tower.ownerPlayer()) && !tower.isDestroyed(lane)
                    && squaredDistance(tower.position()) <= radius * radius)) {
                guardBonus = augmentSnapshot().parameter("job_queen_towers_g1", "attackSpeedBonus", 0.5);
            }
        }
        double speed = pokerBonus;
        if (hasLowAugment(PAPER)) speed *= augmentSnapshot().parameter(PAPER, "speedMultiplier", 2.0);
        return Math.max(1, (int) Math.ceil(interval / (1.0 + speed + jokerRowBonus + guardBonus)));
    }

    private double squaredDistance(GridPosition other) {
        double dx = position().x() - other.x(), dz = position().z() - other.z();
        return dx * dx + dz * dz;
    }
    @Override protected int builderAggroPriority() {return originalCard().map(value -> rules.cardAggro(value.suit())).orElse(super.builderAggroPriority());}

    private boolean hasLowAugment(String id) {
        return rules == QueenBalance.Rules.ADV && pokerBonus > 0 && !isTemporaryCopy() && augmentSnapshot().has(id);
    }

    private double attackShrinkPoints() {
        double points = rules.cardShrinkPoints() * (1.0 + pokerBonus);
        return hasLowAugment(BITE) ? points * (1.0 + augmentSnapshot().parameter(BITE, "shrinkBonus", 0.20)) : points;
    }

    @Override
    public double modifyIncomingDamage(SemionTowerEntity source, DamageSource damageSource, double damage) {
        return damage * (1.0 - incomingDamageReduction());
    }

    @Override
    public void onAttackResolved(SemionTowerEntity source, SemionMonsterEntity target, double attempted,
                                 double outgoing, double dealt, boolean killed) {
        if (target == null || !target.isAlive()) return;
        lastCombatTick = source.level().getGameTime();
        double points = attackShrinkPoints();
        QueenShrink.apply(target, points, rules);
        shrinkNearbyTargets(source, target, points);
    }

    @Override
    public void onDamaged(SemionTowerEntity source, DamageSource damageSource, double amount,
                          double previousHealth, double currentHealth) {
        if (currentHealth < previousHealth) lastCombatTick = source.level().getGameTime();
    }

    @Override
    public void onDeath(PlayerLane lane) {
        runtimeEntity(lane).ifPresent(source -> {
            MonsterAreaEffectRequest request = MonsterAreaEffectRequest.aroundTower(
                    id("queen_card_death"), source, rules.cardDeathRadius(),
                    AreaVfxSpec.onTrigger(AreaVfxStyles.DEBUFF));
            SemionTdApi.areaEffects().applyToMonsters(request, target ->
                    QueenShrink.apply(target, rules.cardDeathShrinkPoints() * (1.0 + pokerBonus), rules)
                            ? AreaEffectOutcome.APPLIED : AreaEffectOutcome.UNCHANGED);
        });
    }

    @Override
    public List<String> runtimeDetailLines() {
        QueenCard value = card().orElse(null);
        if (value == null) return List.of("카드: 추첨 대기");
        return List.of(
                "카드: " + cardLabel(value) + " (" + value.suit().displayName() + ")",
                handDetail(),
                "축소 위력: " + oneDecimal(attackShrinkPoints())
                        + "점 (점당 " + percentInteger(1.0 - rules.shrinkFactorPerPoint()) + " 감소)",
                "공격력 하한: 원본의 " + percentInteger(rules.minimumStatScale()),
                "체력 감소: 처형선까지 별도 적용 · 공속 감소 최대 70%",
                "외형 하한: 원본의 " + percentInteger(rules.minimumVisualScale()),
                (rules == QueenBalance.Rules.ADV ? "작은 패 보너스 " : "족보 보너스: ") + percentInteger(pokerBonus),
                (rules == QueenBalance.Rules.ADV ? "작은 패 추가 체력 +" : "족보 추가 체력: +") + oneDecimal(pokerFlatHealthBonus()),
                "받는 피해 감소: " + percentInteger(incomingDamageReduction())
        );
    }

    private String handDetail() {
        if (rules != QueenBalance.Rules.ADV) return "현재 족보: " + pokerHand.displayName();
        if (waveActive || lane == null) return "작은 패 · " + lowHand;
        QueenLowHand preview = QueenPoker.previewLow(lane, this);
        return "작은 패 예상 · " + preview.label() + " · +" + percentInteger(preview.bonus());
    }

    public double pokerBonus() {return pokerBonus;}

    public String cardLabel() {
        return card().map(this::cardLabel).orElse("추첨 대기");
    }

    private String cardLabel(QueenCard value) {
        if (isJoker()) return "조커 → " + value.label();
        if (mirrored()) return "거울 " + originalCard().orElseThrow().rankLabel() + " → " + value.label();
        return value.label();
    }

    private double incomingDamageReduction() {
        double reduction = pokerBonus;
        if (originalCard().map(QueenCard::suit).orElse(null) == QueenCard.Suit.CLUB) {
            reduction += rules.clubDamageReduction();
        }
        return Math.min(rules.pokerDamageReductionCap(), reduction);
    }

    private double desiredMaxHealth() {
        double base = isJoker() ? type().maxHealth()
                : originalCard().map(value -> rules.cardMaxHealth(value.suit())).orElse(type().maxHealth());
        return base * (1.0 + pokerBonus) + pokerFlatHealthBonus();
    }

    private double pokerFlatHealthBonus() {
        double flat = Math.min(1.0, Math.max(0.0, pokerBonus)) * rules.cardPokerFlatHealthBonusCap();
        return hasLowAugment(PAPER) ? flat * augmentSnapshot().parameter(PAPER, "flatHealthMultiplier", 0.50) : flat;
    }

    private void shrinkNearbyTargets(SemionTowerEntity source, SemionMonsterEntity primary, double points) {
        if (lane == null) return;
        boolean spade = originalCard().map(QueenCard::suit).orElse(null) == QueenCard.Suit.SPADE;
        double radius = spade ? rules.spadeRadius() : rules.cardSplashRadius();
        int extraTargets = spade ? rules.spadeExtraTargets() : rules.cardSplashExtraTargets();
        Set<UUID> allowed = new HashSet<>();
        lane.activeMonsters().stream()
                .filter(monster -> monster.isAlive() && monster.minecraftEntityId() >= 0)
                .map(monster -> lane.arenaWorld().getEntity(monster.minecraftEntityId()))
                .filter(SemionMonsterEntity.class::isInstance).map(SemionMonsterEntity.class::cast)
                .filter(target -> target != primary && target.position().distanceToSqr(primary.position()) <= radius * radius)
                .sorted(Comparator.comparingDouble(target -> target.distanceToSqr(primary)))
                .limit(extraTargets).forEach(target -> allowed.add(target.getUUID()));
        if (allowed.isEmpty()) return;
        MonsterAreaEffectRequest request = MonsterAreaEffectRequest.aroundTarget(
                id(spade ? "queen_spade_shrink" : "queen_card_splash_shrink"), source, primary, radius,
                AreaVfxSpec.onChange(AreaVfxStyles.DEBUFF))
                .withFilter(target -> allowed.contains(target.getUUID()));
        SemionTdApi.areaEffects().applyToMonsters(request, target ->
                QueenShrink.apply(target, points, rules) ? AreaEffectOutcome.APPLIED : AreaEffectOutcome.UNCHANGED);
    }

    private boolean healFamily(PlayerLane lane) {
        Optional<SemionTowerEntity> source = runtimeEntity(lane);
        if (source.isEmpty()) return false;
        TowerAreaEffectRequest request = new TowerAreaEffectRequest(
                id("queen_heart_heal"), source.get(), source.get().position(), rules.heartHealRadius(),
                TowerAreaTargetMode.REGISTERED, true,
                target -> rules == QueenBalance.Rules.ADV
                        ? AdvTowers.belongsTo(target.tower().type(), AdvTowers.Family.QUEEN)
                        : QueenTowers.isQueenTower(target.tower().type()), AreaVfxSpec.onChange(AreaVfxStyles.BUFF));
        double amount = rules.heartHealAmount() * (1.0 + pokerBonus);
        return SemionTdApi.areaEffects().applyToTowers(request, target -> heal(target.tower(), lane, amount)
                ? AreaEffectOutcome.APPLIED : AreaEffectOutcome.UNCHANGED).appliedCount() > 0;
    }

    private boolean heal(Tower tower, PlayerLane lane, double amount) {
        if (tower.health() <= 0.0 || tower.health() >= tower.currentMaxHealth()) return false;
        if (tower instanceof EntityBackedTower backed && backed.entityId().isPresent()
                && lane.arenaWorld().getEntity(backed.entityId().getAsInt()) instanceof SemionTowerEntity entity) {
            return healTarget(entity, amount);
        }
        double before = tower.health();
        tower.syncHealth(before + amount);
        double healed = Math.max(0.0, tower.health() - before);
        recordHealingDone(healed);
        return healed > 0.0;
    }

    private void applyAppearance(SemionTowerEntity entity) {
        QueenCard value = card().orElse(null);
        if (value == null) return;
        entity.setCustomName(Component.literal(cardLabel(value) + " 카드병정"));
        entity.setCustomNameVisible(true);
        ItemStack item = switch (value.suit()) {
            case HEART -> new ItemStack(Items.DYE.red());
            case DIAMOND -> new ItemStack(Items.DIAMOND);
            case CLUB -> new ItemStack(Items.OAK_SAPLING);
            case SPADE -> new ItemStack(Items.IRON_SHOVEL);
        };
        int armorColor = switch (value.suit()) {
            case HEART -> 0xB02E26;
            case DIAMOND -> 0x3AB3DA;
            case CLUB -> 0x5E7C16;
            case SPADE -> 0x1D1D21;
        };
        ItemStack chestplate = new ItemStack(Items.LEATHER_CHESTPLATE);
        chestplate.set(DataComponents.DYED_COLOR, new DyedItemColor(armorColor));
        entity.setItemSlot(EquipmentSlot.MAINHAND, item);
        entity.setItemSlot(EquipmentSlot.CHEST, chestplate);
    }

    private void syncEquipmentVisual() {
        equipmentVisual = TowerEquipmentVisual.sync(equipmentVisual, runtimeEntity(lane).orElse(null));
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(SemionTd.MOD_ID, path);
    }
}
