package kim.biryeong.semiontd.command;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import kim.biryeong.semiontd.tower.adv.AdvTowers;
import kim.biryeong.semiontd.tower.gamble.PokerTableTower;
import kim.biryeong.semiontd.ui.PokerTableDialog;
import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

import net.minecraft.server.players.NameAndId;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.kyori.adventure.text.minimessage.MiniMessage;
import kim.biryeong.semiontd.SemionTd;
import kim.biryeong.semiontd.buildguide.BuildAction;
import kim.biryeong.semiontd.buildguide.BuildGuide;
import kim.biryeong.semiontd.cosmetic.CosmeticCatalog;
import kim.biryeong.semiontd.cosmetic.CosmeticItemSupport;
import kim.biryeong.semiontd.cosmetic.CosmeticService;
import kim.biryeong.semiontd.game.*;
import kim.biryeong.semiontd.job.JobRegistry;
import kim.biryeong.semiontd.job.SemionJob;
import kim.biryeong.semiontd.map.ArenaLoadException;
import kim.biryeong.semiontd.music.SemionMusicLibrary;
import kim.biryeong.semiontd.music.SemionMusicService;
import kim.biryeong.semiontd.rating.PlayerRatingProfile;
import kim.biryeong.semiontd.skybox.SemionSkybox;
import kim.biryeong.semiontd.skybox.SemionSkyboxLibrary;
import kim.biryeong.semiontd.skybox.SemionSkyboxService;
import kim.biryeong.semiontd.summon.SummonMonsterType;
import kim.biryeong.semiontd.summon.SummonResult;
import kim.biryeong.semiontd.summon.SummonResultType;
import kim.biryeong.semiontd.test.TestTowerService;
import kim.biryeong.semiontd.tip.SemionTipService;
import kim.biryeong.semiontd.tower.ProductionTowerCatalog;
import kim.biryeong.semiontd.tower.ProductionTowerService;
import kim.biryeong.semiontd.tower.EntityBackedTower;
import kim.biryeong.semiontd.tower.Tower;
import kim.biryeong.semiontd.tower.TowerPlacementPositions;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.TowerUpgradeOption;
import kim.biryeong.semiontd.entity.tower.vfx.TowerVfxService;
import kim.biryeong.semiontd.tower.adversary.AdversaryVfx;
import kim.biryeong.semiontd.tower.ancientcity.AncientCityVfx;
import kim.biryeong.semiontd.tower.army.ArmyTower;
import kim.biryeong.semiontd.tower.body.BodyTowers;
import kim.biryeong.semiontd.tower.atlantis.AtlantisTowers;
import kim.biryeong.semiontd.tower.atlantis.AtlantisVfx;
import kim.biryeong.semiontd.tower.area.AreaEffectIds;
import kim.biryeong.semiontd.api.area.AreaVfxStyles;
import kim.biryeong.semiontd.tower.engineer.EngineerTrapTower;
import kim.biryeong.semiontd.tower.demonlord.DemonLordIncome;
import kim.biryeong.semiontd.tower.income.IncomeTower;
import kim.biryeong.semiontd.tower.income.IncomeTowerService;
import kim.biryeong.semiontd.tower.demonlord.DemonLordService;
import kim.biryeong.semiontd.tower.demonlord.DemonLordSkillGui;
import kim.biryeong.semiontd.tower.demonlord.DemonLordState;
import kim.biryeong.semiontd.tower.demonlord.DemonLordStates;
import kim.biryeong.semiontd.tower.demonlord.DemonLordStatGui;
import kim.biryeong.semiontd.tower.demonlord.DemonLordSkill;
import kim.biryeong.semiontd.tower.demonlord.DemonLordVfx;
import kim.biryeong.semiontd.tower.futureagency.FutureAgencyTowers;
import kim.biryeong.semiontd.tower.frost.FrostCoolingTower;
import kim.biryeong.semiontd.tower.frost.FrostEruptionCoolingTower;
import kim.biryeong.semiontd.tower.frost.FrostFullOperationService;
import kim.biryeong.semiontd.tower.insect.InsectSpawnerTower;
import kim.biryeong.semiontd.tower.insect.InsectUnitTower;
import kim.biryeong.semiontd.tower.mage.MageProphetTower;
import kim.biryeong.semiontd.tower.mage.MageWizardTower;
import kim.biryeong.semiontd.tower.ocean.OceanVfx;
import kim.biryeong.semiontd.tower.pet.PetRole;
import kim.biryeong.semiontd.tower.pet.PetTower;
import kim.biryeong.semiontd.tower.plant.PlantTowers;
import kim.biryeong.semiontd.tower.plant.PlantVfx;
import kim.biryeong.semiontd.tower.queen.QueenBalance;
import kim.biryeong.semiontd.tower.queen.QueenTowers;
import kim.biryeong.semiontd.tower.succubus.SuccubusTowers;
import kim.biryeong.semiontd.tower.succubus.SuccubusVfx;
import kim.biryeong.semiontd.tower.thunder.ThunderTowers;
import kim.biryeong.semiontd.tower.thunder.ThunderVfx;
import kim.biryeong.semiontd.tower.hero.HeroCompanionRole;
import kim.biryeong.semiontd.tower.hero.HeroCompanionSkinGui;
import kim.biryeong.semiontd.tower.hero.HeroPartyStates;
import kim.biryeong.semiontd.tower.developer.DeveloperPatchGui;
import kim.biryeong.semiontd.tower.developer.DeveloperTower;
import kim.biryeong.semiontd.tower.developer.DeveloperTowers;
import kim.biryeong.semiontd.tower.developer.DeveloperVfx;
import kim.biryeong.semiontd.tower.hero.HeroShopGui;
import kim.biryeong.semiontd.trait.SemionTrait;
import kim.biryeong.semiontd.trait.TraitLoadout;
import kim.biryeong.semiontd.trait.TraitRegistry;
import kim.biryeong.semiontd.trait.TraitSelectionSession;
import kim.biryeong.semiontd.trait.TraitSlot;
import kim.biryeong.semiontd.trait.TraitVfx;
import kim.biryeong.semiontd.ui.SemionText;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.ToIntFunction;
import java.nio.file.Path;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.commands.arguments.IdentifierArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.phys.Vec3;

public final class SemionCommands {
    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();
    private static final long RATING_SOFT_RESET_CONFIRMATION_MILLIS = 30_000L;
    private static final Map<String, Long> RATING_SOFT_RESET_CONFIRMATIONS = new ConcurrentHashMap<>();

    private SemionCommands() {
    }

    private enum DebugBuildGuideView {
        LIST,
        DETAIL,
        TOWER_UI
    }

    private static void success(CommandSourceStack source, String message) {
        source.sendSuccess(() -> SemionText.prefixedPlain(message), false);
    }

    private static void successMini(CommandSourceStack source, String markup) {
        source.sendSuccess(() -> SemionText.prefixedMini(markup), false);
    }

    private static void failure(CommandSourceStack source, String message) {
        source.sendFailure(SemionText.prefixedError(message));
    }

    private static SemionGame playableGame(CommandSourceStack source, SemionGameManager gameManager) throws CommandSyntaxException {
        return gameManager.playableGame(source.getPlayerOrException().getUUID()).orElse(null);
    }

    public static void register(
            CommandDispatcher<CommandSourceStack> dispatcher,
            SemionGameManager gameManager,
            SemionSkyboxService skyboxService,
            SemionMusicService musicService,
            SemionTipService tipService,
            CosmeticService cosmeticService,
            Path configDir
    ) {
        dispatcher.register(literal("semiontd")
                .then(literal("create")
                        .requires(source -> source.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER))
                        .executes(context -> createGame(context.getSource(), gameManager)))
                .then(literal("start")
                        .requires(source -> source.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER))
                        .executes(context -> startGame(context.getSource(), gameManager)))
                .then(literal("end")
                        .requires(source -> source.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER))
                        .executes(context -> resetGame(context.getSource(), gameManager, "강제 종료")))
                .then(literal("reset")
                        .requires(source -> source.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER))
                        .executes(context -> resetGame(context.getSource(), gameManager, "리셋")))
                .then(literal("reload")
                        .requires(source -> source.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER))
                        .executes(context -> reloadConfigs(context.getSource(), gameManager)))
                .then(literal("resourcepack")
                        .requires(source -> source.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER))
                        .then(literal("reload")
                                .executes(context -> reloadResourcePackAssets(
                                        context.getSource(),
                                        gameManager,
                                        skyboxService,
                                        musicService,
                                        configDir
                                ))))
                .then(literal("testmode")
                        .requires(source -> source.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER))
                        .then(argument("enabled", BoolArgumentType.bool())
                                .executes(context -> setTestMode(
                                        context.getSource(),
                                        gameManager,
                                        BoolArgumentType.getBool(context, "enabled")
                                ))))
                .then(literal("autojoin")
                        .requires(source -> source.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER))
                        .executes(context -> autojoin(context.getSource(), gameManager)))
                .then(literal("playerlimit")
                        .requires(source -> source.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER))
                        .then(literal("add")
                                .then(argument("player", GameProfileArgument.gameProfile())
                                        .executes(context -> withProfiles(context, gameManager, profiles ->
                                                addPlayerLimitBypass(context.getSource(), gameManager, profiles)))))
                        .then(literal("remove")
                                .then(argument("player", GameProfileArgument.gameProfile())
                                        .executes(context -> withProfiles(context, gameManager, profiles ->
                                                removePlayerLimitBypass(context.getSource(), gameManager, profiles)))))
                        .then(literal("list")
                                .executes(context -> listPlayerLimitBypasses(context.getSource(), gameManager))))
                .then(literal("ready")
                        .executes(context -> ready(context.getSource(), gameManager)))
                .then(literal("unready")
                        .executes(context -> unready(context.getSource(), gameManager)))
                .then(literal("spectate")
                        .executes(context -> spectate(context.getSource(), gameManager))
                        .then(argument("team", StringArgumentType.word())
                                .executes(context -> spectate(
                                        context.getSource(),
                                        gameManager,
                                        StringArgumentType.getString(context, "team")
                                ))))
                .then(sandboxCommand("sandbox", gameManager))
                .then(literal("economy")
                        .executes(context -> economy(context.getSource(), gameManager)))
                .then(literal("money")
                        .then(literal("request")
                                .then(argument("amount", IntegerArgumentType.integer(1))
                                        .executes(context -> requestTeamMoney(
                                                context.getSource(),
                                                gameManager,
                                                IntegerArgumentType.getInteger(context, "amount")
                                        ))))
                        .then(literal("accept")
                                .then(argument("requestId", StringArgumentType.word())
                                        .executes(context -> acceptTeamMoney(
                                                context.getSource(),
                                                gameManager,
                                                StringArgumentType.getString(context, "requestId")
                                        )))))
                .then(literal("profile")
                        .executes(context -> profile(context.getSource(), gameManager)))
                .then(cosmeticCommand("cosmetic", gameManager, cosmeticService))
                .then(skyboxCommand("skybox", skyboxService))
                .then(tipCommand("tip", gameManager, tipService))
                .then(literal("rating")
                        .executes(context -> rating(context.getSource(), gameManager))
                        .then(literal("top")
                                .executes(context -> ratingTop(context.getSource(), gameManager)))
                        .then(literal("softreset")
                                .requires(source -> source.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER))
                                .executes(context -> ratingSoftReset(context.getSource(), gameManager))))
                .then(literal("job")
                        .then(literal("list")
                                .executes(context -> listJobs(context.getSource())))
                        .then(literal("manage")
                                .requires(source -> source.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER))
                                .executes(context -> manageJobs(context.getSource(), gameManager, null))
                                .then(literal("official")
                                        .executes(context -> manageJobs(context.getSource(), gameManager, JobRegistry.Category.OFFICIAL)))
                                .then(literal("creative")
                                        .executes(context -> manageJobs(context.getSource(), gameManager, JobRegistry.Category.CREATIVE)))
                                .then(literal("experimental")
                                        .executes(context -> manageJobs(context.getSource(), gameManager, JobRegistry.Category.EXPERIMENTAL))))
                        .then(literal("enable")
                                .requires(source -> source.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER))
                                .then(argument("id", StringArgumentType.string())
                                        .suggests((context, builder) -> SharedSuggestionProvider.suggest(
                                                JobRegistry.all().stream()
                                                        .filter(job -> job != JobRegistry.defaultJob())
                                                        .filter(job -> !JobRegistry.isEnabled(job))
                                                        .map(job -> job.id().getPath()),
                                                builder
                                        ))
                                        .executes(context -> setJobEnabled(
                                                context.getSource(),
                                                gameManager,
                                                StringArgumentType.getString(context, "id"),
                                                true
                                        ))))
                        .then(literal("disable")
                                .requires(source -> source.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER))
                                .then(argument("id", StringArgumentType.string())
                                        .suggests((context, builder) -> SharedSuggestionProvider.suggest(
                                                JobRegistry.all().stream()
                                                        .filter(job -> job != JobRegistry.defaultJob())
                                                        .filter(JobRegistry::isEnabled)
                                                        .map(job -> job.id().getPath()),
                                                builder
                                        ))
                                        .executes(context -> setJobEnabled(
                                                context.getSource(),
                                                gameManager,
                                                StringArgumentType.getString(context, "id"),
                                                false
                                        ))))
                        .then(literal("stats")
                                .executes(context -> jobStatisticsDialog(context.getSource(), gameManager))
                                .then(literal("official")
                                        .executes(context -> jobStatisticsDialog(context.getSource(), gameManager, JobRegistry.Category.OFFICIAL)))
                                .then(literal("creative")
                                        .executes(context -> jobStatisticsDialog(context.getSource(), gameManager, JobRegistry.Category.CREATIVE)))
                                .then(literal("experimental")
                                        .executes(context -> jobStatisticsDialog(context.getSource(), gameManager, JobRegistry.Category.EXPERIMENTAL)))
                                .then(argument("id", IdentifierArgument.id())
                                        .executes(context -> jobStatisticsDetailDialog(
                                                context.getSource(),
                                                gameManager,
                                                IdentifierArgument.getId(context, "id").toString()
                                        ))))
                        .then(literal("ui")
                                .executes(context -> jobDialog(context.getSource(), gameManager))
                                .then(literal("official")
                                        .executes(context -> jobDialog(context.getSource(), gameManager, JobRegistry.Category.OFFICIAL)))
                                .then(literal("creative")
                                        .executes(context -> jobDialog(context.getSource(), gameManager, JobRegistry.Category.CREATIVE)))
                                .then(literal("experimental")
                                        .executes(context -> jobDialog(context.getSource(), gameManager, JobRegistry.Category.EXPERIMENTAL))))
                        .then(literal("current")
                                .executes(context -> currentJob(context.getSource(), gameManager)))
                        .then(literal("select")
                                .then(argument("id", StringArgumentType.string())
                                        .executes(context -> selectJob(
                                                context.getSource(),
                                                gameManager,
                                                StringArgumentType.getString(context, "id")
                                        )))))
                .then(traitCommand("trait", gameManager))
                .then(literal("augment")
                        .executes(context -> augment(context.getSource(), gameManager, "ui current"))
                        .then(argument("input", StringArgumentType.greedyString())
                                .executes(context -> augment(context.getSource(), gameManager,
                                        StringArgumentType.getString(context, "input")))))
                .then(literal("developer")
                        .then(literal("console")
                                .executes(context -> developerConsole(context.getSource(), gameManager, null))
                                .then(argument("x", IntegerArgumentType.integer())
                                        .then(argument("y", IntegerArgumentType.integer())
                                                .then(argument("z", IntegerArgumentType.integer())
                                                        .executes(context -> developerConsole(
                                                                context.getSource(),
                                                                gameManager,
                                                                new GridPosition(
                                                                        IntegerArgumentType.getInteger(context, "x"),
                                                                        IntegerArgumentType.getInteger(context, "y"),
                                                                        IntegerArgumentType.getInteger(context, "z")
                                                                )
                                                        )))))))
                .then(literal("gardener")
                        .executes(context -> gardenerSkills(context.getSource(), gameManager)))
                .then(literal("hero")
                        .then(literal("skin")
                                .executes(context -> heroSkin(context.getSource(), gameManager)))
                        .then(literal("shop")
                                .executes(context -> heroShop(context.getSource(), gameManager)))
                        .then(literal("quest")
                                .executes(context -> heroQuest(context.getSource(), gameManager)))
                        .then(literal("party")
                                .executes(context -> heroParty(context.getSource(), gameManager)))
                        .then(literal("companion")
                                .then(argument("role", StringArgumentType.word())
                                        .suggests((context, builder) -> SharedSuggestionProvider.suggest(
                                                java.util.Arrays.stream(HeroCompanionRole.values()).map(HeroCompanionRole::id),
                                                builder
                                        ))
                                        .executes(context -> heroCompanion(
                                                context.getSource(),
                                                gameManager,
                                                StringArgumentType.getString(context, "role")
                                        )))))
                .then(literal("blueprint")
                        .executes(context -> blueprintLibraryGui(context.getSource(), gameManager))
                        .then(literal("design")
                                .executes(context -> blueprintEditorGui(context.getSource(), gameManager)))
                        .then(literal("list")
                                .executes(context -> blueprintList(context.getSource(), gameManager)))
                        .then(literal("delete")
                                .then(argument("number", IntegerArgumentType.integer(1))
                                        .executes(context -> blueprintDelete(context.getSource(), gameManager,
                                                IntegerArgumentType.getInteger(context, "number")))))
                        .then(literal("visuals")
                                .executes(context -> blueprintVisuals(context.getSource(), null))
                                .then(argument("filter", StringArgumentType.greedyString())
                                        .executes(context -> blueprintVisuals(
                                                context.getSource(), StringArgumentType.getString(context, "filter")))))
                        .then(literal("price")
                                .then(argument("health", DoubleArgumentType.doubleArg(1.0))
                                        .then(argument("damage", DoubleArgumentType.doubleArg(0.0))
                                                .then(argument("interval", IntegerArgumentType.integer(1))
                                                        .then(argument("range", DoubleArgumentType.doubleArg(0.0))
                                                                .executes(context -> blueprintPrice(
                                                                        context.getSource(), blueprintStatsArgument(context, "-")))
                                                                .then(argument("options", StringArgumentType.word())
                                                                        .executes(context -> blueprintPrice(context.getSource(),
                                                                                blueprintStatsArgument(context,
                                                                                        StringArgumentType.getString(context, "options"))))))))))
                        .then(literal("create")
                                .then(argument("health", DoubleArgumentType.doubleArg(1.0))
                                        .then(argument("damage", DoubleArgumentType.doubleArg(0.0))
                                                .then(argument("interval", IntegerArgumentType.integer(1))
                                                        .then(argument("range", DoubleArgumentType.doubleArg(0.0))
                                                                .then(argument("visual", StringArgumentType.word())
                                                                        .then(argument("options", StringArgumentType.word())
                                                                                .then(argument("name", StringArgumentType.greedyString())
                                                                                        .executes(context -> blueprintCreate(
                                                                                                context.getSource(),
                                                                                                gameManager,
                                                                                                blueprintStatsArgument(context,
                                                                                                        StringArgumentType.getString(context, "options")),
                                                                                                StringArgumentType.getString(context, "visual"),
                                                                                                StringArgumentType.getString(context, "name")
                                                                                        )))))))))))
                .then(literal("demonlord")
                        .then(literal("skills")
                                .executes(context -> demonLordSkills(context.getSource(), gameManager)))
                        .then(literal("stats")
                                .executes(context -> demonLordStats(context.getSource(), gameManager)))
                        .then(literal("income")
                                .executes(context -> demonLordIncome(context.getSource(), gameManager, null, null))
                                .then(literal("on")
                                        .executes(context -> demonLordIncome(
                                                context.getSource(), gameManager, true, null)))
                                .then(literal("off")
                                        .executes(context -> demonLordIncome(
                                                context.getSource(), gameManager, false, null)))
                                .then(literal("set")
                                        .then(argument("percent", DoubleArgumentType.doubleArg(0.0, 100.0))
                                                .executes(context -> demonLordIncome(
                                                        context.getSource(),
                                                        gameManager,
                                                        null,
                                                        DoubleArgumentType.getDouble(context, "percent")
                                                ))))))
                .then(literal("tower")
                        .then(literal("list")
                                .executes(context -> listProductionTowers(context.getSource(), gameManager)))
                        .then(literal("ui")
                                .executes(context -> towerDialog(context.getSource(), gameManager))
                                .then(argument("group", StringArgumentType.greedyString())
                                        .executes(context -> towerDialog(
                                                context.getSource(),
                                                gameManager,
                                                StringArgumentType.getString(context, "group")
                                        ))))
                        .then(literal("limitup")
                                .executes(context -> towerLimitUp(context.getSource(), gameManager)))
                        .then(literal("build")
                                .then(argument("id", StringArgumentType.word())
                                        .executes(context -> buildProductionTower(
                                                context.getSource(),
                                                gameManager,
                                                StringArgumentType.getString(context, "id")
                                        ))))
                        .then(literal("sell")
                                .executes(context -> sellTower(context.getSource(), gameManager))
                                .then(argument("x", IntegerArgumentType.integer())
                                        .then(argument("y", IntegerArgumentType.integer())
                                                .then(argument("z", IntegerArgumentType.integer())
                                                        .executes(context -> sellTower(
                                                                context.getSource(),
                                                                gameManager,
                                                                new GridPosition(
                                                                        IntegerArgumentType.getInteger(context, "x"),
                                                                        IntegerArgumentType.getInteger(context, "y"),
                                                                        IntegerArgumentType.getInteger(context, "z")
                                                                )
                                                        ))))))
                        .then(literal("test")
                                .executes(context -> placeTestTower(context.getSource(), gameManager)))
                        .then(literal("upgrades")
                                .executes(context -> listTowerUpgrades(context.getSource(), gameManager)))
                        .then(literal("upgrade")
                                .then(argument("id", StringArgumentType.word())
                                        .executes(context -> upgradeTower(
                                                context.getSource(),
                                                gameManager,
                                                StringArgumentType.getString(context, "id")
                                        ))
                                        .then(argument("x", IntegerArgumentType.integer())
                                                .then(argument("y", IntegerArgumentType.integer())
                                                        .then(argument("z", IntegerArgumentType.integer())
                                                                .executes(context -> upgradeTower(
                                                                        context.getSource(),
                                                                        gameManager,
                                                                        StringArgumentType.getString(context, "id"),
                                                                        new GridPosition(
                                                                                IntegerArgumentType.getInteger(context, "x"),
                                                                                IntegerArgumentType.getInteger(context, "y"),
                                                                                IntegerArgumentType.getInteger(context, "z")
                                                                        )
                                                                ))))))))
                .then(pokerCommand(gameManager))
                .then(literal("gasup")
                        .executes(context -> emeraldUp(context.getSource(), gameManager)))
                .then(literal("emeraldup")
                        .executes(context -> emeraldUp(context.getSource(), gameManager)))
                .then(literal("summon")
                        .then(argument("id", StringArgumentType.word())
                                .executes(context -> summon(
                                        context.getSource(),
                                        gameManager,
                                        StringArgumentType.getString(context, "id")
                                ))))
                .then(literal("income")
                        .executes(context -> incomeTowerDialog(context.getSource(), gameManager))
                        .then(literal("ui")
                                .executes(context -> incomeTowerDialog(context.getSource(), gameManager)))
                        .then(literal("build")
                                .then(argument("id", StringArgumentType.word())
                                        .executes(context -> buildIncomeTower(
                                                context.getSource(),
                                                gameManager,
                                                StringArgumentType.getString(context, "id")
                                        ))))
                        .then(literal("upgrade")
                                .then(incomeTowerPosition(context -> upgradeIncomeTower(
                                        context.getSource(), gameManager, incomeTowerPosition(context)))))
                        .then(literal("sell")
                                .then(incomeTowerPosition(context -> sellIncomeTower(
                                        context.getSource(), gameManager, incomeTowerPosition(context))))))
                .then(literal("summons")
                        .executes(context -> summons(context.getSource(), gameManager)))
                .then(literal("summonui")
                        .executes(context -> summonDialog(context.getSource(), gameManager, 1))
                        .then(argument("page", IntegerArgumentType.integer(1))
                                .executes(context -> summonDialog(
                                        context.getSource(),
                                        gameManager,
                                        IntegerArgumentType.getInteger(context, "page")
                                ))))
                .then(literal("leader")
                        .then(literal("target")
                                .then(argument("team", StringArgumentType.word())
                                        .executes(context -> leaderTarget(
                                                context.getSource(),
                                                gameManager,
                                                StringArgumentType.getString(context, "team")
                                        )))))
                .then(literal("killboss")
                        .requires(source -> source.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER))
                        .then(argument("team", StringArgumentType.word())
                                .executes(context -> killBoss(
                                        context.getSource(),
                                        gameManager,
                                        StringArgumentType.getString(context, "team")
                                ))))
                .then(literal("status")
                        .executes(context -> status(context.getSource(), gameManager))
                        .then(literal("teams")
                                .executes(context -> statusTeams(context.getSource(), gameManager)))
                        .then(literal("lanes")
                                .executes(context -> statusLanes(context.getSource(), gameManager)))
                        .then(literal("players")
                                .executes(context -> statusPlayers(context.getSource(), gameManager))))
                .then(literal("ui")
                        .executes(context -> statusDialog(context.getSource(), gameManager))));

        dispatcher.register(literal("직업")
                .executes(context -> jobDialog(context.getSource(), gameManager)));
        dispatcher.register(literal("치장")
                .executes(context -> openCosmeticShop(context.getSource(), cosmeticService)));
        dispatcher.register(skyboxCommand("스카이박스", skyboxService));
        dispatcher.register(traitCommand("특성", gameManager));
        dispatcher.register(literal("증강")
                .executes(context -> augment(context.getSource(), gameManager, "ui current"))
                .then(literal("목록")
                        .executes(context -> augment(context.getSource(), gameManager, "ui history")))
                .then(literal("설정")
                        .executes(context -> augment(context.getSource(), gameManager, "ui history"))));
        dispatcher.register(literal("레이팅")
                .executes(context -> rating(context.getSource(), gameManager))
                .then(literal("순위")
                        .executes(context -> ratingTop(context.getSource(), gameManager)))
                .then(literal("top")
                        .executes(context -> ratingTop(context.getSource(), gameManager))));
        dispatcher.register(literal("랭크")
                .executes(context -> rating(context.getSource(), gameManager))
                .then(literal("순위")
                        .executes(context -> ratingTop(context.getSource(), gameManager)))
                .then(literal("top")
                        .executes(context -> ratingTop(context.getSource(), gameManager))));
        dispatcher.register(literal("순위")
                .executes(context -> ratingTop(context.getSource(), gameManager)));
        dispatcher.register(literal("준비")
                .executes(context -> ready(context.getSource(), gameManager)));
        dispatcher.register(literal("중도참여")
                .executes(context -> lateJoin(context.getSource(), gameManager)));
        dispatcher.register(literal("미드희망")
                .executes(context -> requestMidLane(context.getSource(), gameManager)));
        dispatcher.register(literal("피해량보기")
                .executes(context -> toggleDamageView(context.getSource(), gameManager)));
        dispatcher.register(literal("요청")
                .then(argument("amount", IntegerArgumentType.integer(1))
                        .executes(context -> requestTeamMoney(
                                context.getSource(),
                                gameManager,
                                IntegerArgumentType.getInteger(context, "amount")
                        ))));
        dispatcher.register(sandboxCommand("샌드박스", gameManager));
        dispatcher.register(tutorialCommand(gameManager));
        dispatcher.register(literal("빌드")
                .then(literal("기록")
                        .then(argument("title", StringArgumentType.greedyString())
                                .executes(context -> publishBuild(
                                        context.getSource(),
                                        gameManager,
                                        StringArgumentType.getString(context, "title")
                                ))))
                .then(literal("추적")
                        .then(argument("code", StringArgumentType.word())
                                .executes(context -> trackBuild(
                                        context.getSource(),
                                        gameManager,
                                        StringArgumentType.getString(context, "code")
                                ))))
                .then(literal("목록")
                        .executes(context -> buildListDialog(context.getSource(), gameManager))));

        dispatcher.register(literal("semiontd-internal")
                .then(literal("build")
                        .then(literal("list")
                                .then(argument("publicPage", IntegerArgumentType.integer(1))
                                        .then(argument("myPage", IntegerArgumentType.integer(1))
                                                .executes(context -> buildListDialog(
                                                        context.getSource(),
                                                        gameManager,
                                                        IntegerArgumentType.getInteger(context, "publicPage"),
                                                        IntegerArgumentType.getInteger(context, "myPage")
                                                )))))
                        .then(literal("track")
                                .then(argument("code", StringArgumentType.word())
                                        .executes(context -> trackBuild(
                                                context.getSource(),
                                                gameManager,
                                                StringArgumentType.getString(context, "code")
                                        ))))
                        .then(literal("detail")
                                .then(argument("code", StringArgumentType.word())
                                        .executes(context -> showBuildDetails(
                                                context.getSource(),
                                                gameManager,
                                                StringArgumentType.getString(context, "code")
                                        ))))
                        .then(literal("public")
                                .then(argument("code", StringArgumentType.word())
                                        .executes(context -> setBuildVisibility(
                                                context.getSource(),
                                                gameManager,
                                                StringArgumentType.getString(context, "code"),
                                                BuildGuide.VISIBILITY_PUBLIC
                                        ))))
                        .then(literal("private")
                                .then(argument("code", StringArgumentType.word())
                                        .executes(context -> setBuildVisibility(
                                                context.getSource(),
                                                gameManager,
                                                StringArgumentType.getString(context, "code"),
                                                BuildGuide.VISIBILITY_PRIVATE
                                        ))))
                        .then(literal("delete")
                                .then(argument("code", StringArgumentType.word())
                                        .executes(context -> deleteBuild(
                                                context.getSource(),
                                                gameManager,
                                                StringArgumentType.getString(context, "code")
                                        ))))
                        .then(literal("clear")
                                .executes(context -> clearTrackedBuild(context.getSource(), gameManager)))));

        dispatcher.register(literal("semiontd-debug")
                .requires(source -> source.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER))
                .then(literal("towerui")
                        .executes(context -> debugTowerDialog(context.getSource(), gameManager)))
                .then(literal("tower")
                        .then(literal("ui")
                                .executes(context -> debugTowerDialog(context.getSource(), gameManager))))
                .then(literal("vfx")
                        .then(literal("stats")
                                .executes(context -> debugVfxStats(context.getSource())))
                        .then(literal("reset")
                                .executes(context -> resetVfxStats(context.getSource())))
                        .then(literal("warlock_sacrifice")
                                .executes(context -> debugWarlockSacrificeVfx(context.getSource())))
                        .then(literal("transcendence")
                                .executes(context -> debugTranscendenceVfx(context.getSource())))
                        .then(literal("ignite")
                                .executes(context -> debugIgniteVfx(context.getSource())))
                        .then(literal("magic_hit")
                                .executes(context -> debugMagicHitVfx(context.getSource())))
                        .then(literal("ocean_supply")
                                .executes(context -> debugOceanSupplyVfx(context.getSource())))
                        .then(literal("ocean_dehydrated")
                                .executes(context -> debugOceanDehydratedVfx(context.getSource())))
                        .then(literal("frost")
                                .then(literal("wave")
                                        .executes(context -> debugFrostVfx(
                                                context.getSource(), gameManager, "wave")))
                                .then(literal("aura")
                                        .executes(context -> debugFrostVfx(
                                                context.getSource(), gameManager, "aura")))
                                .then(literal("full_operation")
                                        .executes(context -> debugFrostVfx(
                                                context.getSource(), gameManager, "full_operation"))))
                        .then(literal("ancient_city")
                                .then(literal("growth")
                                        .executes(context -> debugAncientCityVfx(context.getSource(), AncientCityVfx.DebugKind.GROWTH)))
                                .then(literal("catalyst")
                                        .executes(context -> debugAncientCityVfx(context.getSource(), AncientCityVfx.DebugKind.CATALYST)))
                                .then(literal("sensor")
                                        .executes(context -> debugAncientCityVfx(context.getSource(), AncientCityVfx.DebugKind.SENSOR)))
                                .then(literal("shriek")
                                        .executes(context -> debugAncientCityVfx(context.getSource(), AncientCityVfx.DebugKind.SHRIEK)))
                                .then(literal("warden")
                                        .executes(context -> debugAncientCityVfx(context.getSource(), AncientCityVfx.DebugKind.WARDEN))))
                        .then(literal("adversary")
                                .then(literal("breeze")
                                        .executes(context -> debugAdversaryVfx(context.getSource(), AdversaryVfx.DebugKind.BREEZE)))
                                .then(literal("golden")
                                        .executes(context -> debugAdversaryVfx(context.getSource(), AdversaryVfx.DebugKind.GOLDEN)))
                                .then(literal("shield")
                                        .executes(context -> debugAdversaryVfx(context.getSource(), AdversaryVfx.DebugKind.SHIELD)))
                                .then(literal("support")
                                        .executes(context -> debugAdversaryVfx(context.getSource(), AdversaryVfx.DebugKind.SUPPORT)))
                                .then(literal("firework")
                                        .executes(context -> debugAdversaryVfx(context.getSource(), AdversaryVfx.DebugKind.FIREWORK)))
                                .then(literal("mace")
                                        .executes(context -> debugAdversaryVfx(context.getSource(), AdversaryVfx.DebugKind.MACE)))
                                .then(literal("sculk")
                                        .executes(context -> debugAdversaryVfx(context.getSource(), AdversaryVfx.DebugKind.SCULK))))
                        .then(literal("atlantis")
                                .then(literal("zone")
                                        .executes(context -> debugAtlantisVfx(
                                                context.getSource(), gameManager, AtlantisVfx.DebugKind.ZONE)))
                                .then(literal("burst")
                                        .executes(context -> debugAtlantisVfx(
                                                context.getSource(), gameManager, AtlantisVfx.DebugKind.BURST))))
                        .then(literal("future_agency")
                                .then(literal("carry")
                                        .executes(context -> debugFutureAgencyVfx(
                                                context.getSource(), gameManager, false)))
                                .then(literal("suppression")
                                        .executes(context -> debugFutureAgencyVfx(
                                                context.getSource(), gameManager, true))))
                        .then(literal("queen")
                                .then(literal("shrink")
                                        .executes(context -> debugQueenVfx(
                                                context.getSource(), gameManager, false)))
                                .then(literal("giant")
                                        .executes(context -> debugQueenVfx(
                                                context.getSource(), gameManager, true))))
                        .then(literal("engineer")
                                .then(literal("power")
                                        .executes(context -> debugEngineerVfx(
                                                context.getSource(), gameManager, false)))
                                .then(literal("tnt")
                                        .executes(context -> debugEngineerVfx(
                                                context.getSource(), gameManager, true))))
                        .then(literal("mage")
                                .then(literal("spell")
                                        .executes(context -> debugMageVfx(
                                                context.getSource(), gameManager, false)))
                                .then(literal("prophecy")
                                        .executes(context -> debugMageVfx(
                                                context.getSource(), gameManager, true))))
                        .then(literal("insect")
                                .then(literal("radius")
                                        .executes(context -> debugInsectVfx(
                                                context.getSource(), gameManager, "radius")))
                                .then(literal("revive")
                                        .executes(context -> debugInsectVfx(
                                                context.getSource(), gameManager, "revive")))
                                .then(literal("explosion")
                                        .executes(context -> debugInsectVfx(
                                                context.getSource(), gameManager, "explosion"))))
                        .then(literal("army")
                                .then(literal("promotion")
                                        .executes(context -> debugArmyVfx(
                                                context.getSource(), gameManager, ArmyTower.DebugVfx.PROMOTION)))
                                .then(literal("command")
                                        .executes(context -> debugArmyVfx(
                                                context.getSource(), gameManager, ArmyTower.DebugVfx.COMMAND)))
                                .then(literal("barrage")
                                        .executes(context -> debugArmyVfx(
                                                context.getSource(), gameManager, ArmyTower.DebugVfx.BARRAGE)))
                                .then(literal("discharge")
                                        .executes(context -> debugArmyVfx(
                                                context.getSource(), gameManager, ArmyTower.DebugVfx.DISCHARGE))))
                        .then(literal("plant")
                                .then(literal("lob")
                                        .executes(context -> debugPlantVfx(context.getSource(), gameManager))))
                        .then(literal("thunder")
                                .then(literal("arc")
                                        .executes(context -> debugThunderVfx(
                                                context.getSource(), gameManager, ThunderVfx.DebugKind.ARC)))
                                .then(literal("discharge")
                                        .executes(context -> debugThunderVfx(
                                                context.getSource(), gameManager, ThunderVfx.DebugKind.DISCHARGE))))
                        .then(literal("succubus")
                                .then(literal("stack")
                                        .executes(context -> debugSuccubusVfx(
                                                context.getSource(), SuccubusVfx.DebugKind.STACK)))
                                .then(literal("sleep")
                                        .executes(context -> debugSuccubusVfx(
                                                context.getSource(), SuccubusVfx.DebugKind.SLEEP)))
                                .then(literal("smoke")
                                        .executes(context -> debugSuccubusVfx(
                                                context.getSource(), SuccubusVfx.DebugKind.SMOKE)))
                                .then(literal("wake")
                                        .executes(context -> debugSuccubusVfx(
                                                context.getSource(), SuccubusVfx.DebugKind.WAKE)))
                                .then(literal("absorb")
                                        .executes(context -> debugSuccubusVfx(
                                                context.getSource(), SuccubusVfx.DebugKind.ABSORB))))
                        .then(literal("body")
                                .then(literal("heartbeat")
                                        .executes(context -> debugBodyVfx(
                                                context.getSource(), gameManager, BodyTowers.Role.HEART)))
                                .then(literal("eye_laser")
                                        .executes(context -> debugBodyVfx(
                                                context.getSource(), gameManager, BodyTowers.Role.EYE))))
                        .then(literal("pet")
                                .then(literal("heal")
                                        .executes(context -> debugPetHealVfx(
                                                context.getSource(), gameManager))))
                        .then(literal("developer")
                                .then(literal("attack")
                                        .executes(context -> debugDeveloperVfx(
                                                context.getSource(), gameManager, DeveloperVfx.DebugKind.ATTACK)))
                                .then(literal("patch")
                                        .executes(context -> debugDeveloperVfx(
                                                context.getSource(), gameManager, DeveloperVfx.DebugKind.PATCH)))
                                .then(literal("hotfix")
                                        .executes(context -> debugDeveloperVfx(
                                                context.getSource(), gameManager, DeveloperVfx.DebugKind.HOTFIX)))
                                .then(literal("reproduce")
                                        .executes(context -> debugDeveloperVfx(
                                                context.getSource(), gameManager, DeveloperVfx.DebugKind.REPRODUCE)))
                                .then(literal("maintenance")
                                        .executes(context -> debugDeveloperVfx(
                                                context.getSource(), gameManager, DeveloperVfx.DebugKind.MAINTENANCE)))
                                .then(literal("pin")
                                        .executes(context -> debugDeveloperVfx(
                                                context.getSource(), gameManager, DeveloperVfx.DebugKind.PIN))))
                        .then(literal("demon_lord")
                                .then(argument("skill", StringArgumentType.word())
                                        .suggests((context, builder) -> SharedSuggestionProvider.suggest(
                                                java.util.Arrays.stream(DemonLordSkill.values())
                                                        .map(DemonLordSkill::key), builder))
                                        .executes(context -> debugDemonLordVfx(
                                                context.getSource(), gameManager,
                                                StringArgumentType.getString(context, "skill")))))
                )
                .then(literal("summonui")
                        .executes(context -> debugSummonDialog(context.getSource(), gameManager, 1))
                        .then(argument("page", IntegerArgumentType.integer(1))
                                .executes(context -> debugSummonDialog(
                                        context.getSource(),
                                        gameManager,
                                        IntegerArgumentType.getInteger(context, "page")
                                ))))
                .then(literal("summon")
                        .then(literal("ui")
                                .executes(context -> debugSummonDialog(context.getSource(), gameManager, 1))
                                .then(argument("page", IntegerArgumentType.integer(1))
                                        .executes(context -> debugSummonDialog(
                                                context.getSource(),
                                                gameManager,
                                                IntegerArgumentType.getInteger(context, "page")
                                        )))))
                .then(literal("give")
                        .then(literal("diamond")
                                .then(argument("amount", IntegerArgumentType.integer(1))
                                        .executes(context -> debugGiveCurrency(
                                                context.getSource(),
                                                gameManager,
                                                CurrencyDebugType.DIAMOND,
                                                IntegerArgumentType.getInteger(context, "amount"),
                                                null
                                        ))
                                        .then(argument("player", EntityArgument.player())
                                                .executes(context -> debugGiveCurrency(
                                                        context.getSource(),
                                                        gameManager,
                                                        CurrencyDebugType.DIAMOND,
                                                        IntegerArgumentType.getInteger(context, "amount"),
                                                        EntityArgument.getPlayer(context, "player")
                                                )))))
                        .then(literal("emerald")
                                .then(argument("amount", IntegerArgumentType.integer(1))
                                        .executes(context -> debugGiveCurrency(
                                                context.getSource(),
                                                gameManager,
                                                CurrencyDebugType.EMERALD,
                                                IntegerArgumentType.getInteger(context, "amount"),
                                                null
                                        ))
                                        .then(argument("player", EntityArgument.player())
                                                .executes(context -> debugGiveCurrency(
                                                        context.getSource(),
                                                        gameManager,
                                                        CurrencyDebugType.EMERALD,
                                                        IntegerArgumentType.getInteger(context, "amount"),
                                                        EntityArgument.getPlayer(context, "player")
                                                ))))))
                .then(literal("buildguide")
                        .executes(context -> debugBuildGuideVisual(context.getSource(), gameManager, DebugBuildGuideView.LIST))
                        .then(literal("list")
                                .executes(context -> debugBuildGuideVisual(context.getSource(), gameManager, DebugBuildGuideView.LIST)))
                        .then(literal("detail")
                                .executes(context -> debugBuildGuideVisual(context.getSource(), gameManager, DebugBuildGuideView.DETAIL)))
                        .then(literal("towerui")
                                .executes(context -> debugBuildGuideVisual(context.getSource(), gameManager, DebugBuildGuideView.TOWER_UI)))));
    }

    private static int debugVfxStats(CommandSourceStack source) {
        success(source, TowerVfxService.statsSummary());
        return 1;
    }

    private static int debugWarlockSacrificeVfx(CommandSourceStack source) throws CommandSyntaxException {
        TowerVfxService.showWarlockSacrificeDebug(source.getPlayerOrException());
        success(source, "흑마법사 흡수 VFX를 재생했습니다.");
        return 1;
    }

    private static int debugTranscendenceVfx(CommandSourceStack source) throws CommandSyntaxException {
        TowerVfxService.showTranscendenceDebug(source.getPlayerOrException());
        success(source, "초월 VFX를 재생했습니다.");
        return 1;
    }

    private static int debugIgniteVfx(CommandSourceStack source) throws CommandSyntaxException {
        TraitVfx.showIgniteDebug(source.getPlayerOrException());
        success(source, "점화 VFX를 4초간 재생합니다.");
        return 1;
    }

    private static int debugMagicHitVfx(CommandSourceStack source) throws CommandSyntaxException {
        TowerVfxService.showMagicHitDebug(source.getPlayerOrException());
        success(source, "마법 피해 적중 VFX를 재생했습니다.");
        return 1;
    }

    private static int debugAdversaryVfx(
            CommandSourceStack source,
            AdversaryVfx.DebugKind kind
    ) throws CommandSyntaxException {
        AdversaryVfx.showDebug(source.getPlayerOrException(), kind);
        success(source, "대적자 " + kind.name().toLowerCase(java.util.Locale.ROOT) + " VFX를 재생했습니다.");
        return 1;
    }

    private static int debugAtlantisVfx(
            CommandSourceStack source,
            SemionGameManager gameManager,
            AtlantisVfx.DebugKind kind
    ) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        SemionGame game = playableGame(source, gameManager);
        PlayerLane lane = game == null ? null : game.playerLane(player.getUUID()).orElse(null);
        if (lane == null) {
            failure(source, "아틀란티스 VFX를 재생할 샌드박스 또는 경기 라인이 없습니다.");
            return 0;
        }
        for (Tower tower : lane.towers()) {
            if (!AtlantisTowers.isAtlantisTower(tower.type()) || !(tower instanceof EntityBackedTower backed)) {
                continue;
            }
            var entity = backed.entityId().isPresent() ? lane.arenaWorld().getEntity(backed.entityId().getAsInt()) : null;
            if (entity instanceof kim.biryeong.semiontd.entity.tower.SemionTowerEntity towerEntity
                    && towerEntity.isAlive()) {
                AtlantisVfx.showDebug(towerEntity, player, kind);
                success(source, "아틀란티스 " + kind.name().toLowerCase(java.util.Locale.ROOT) + " VFX를 재생했습니다.");
                return 1;
            }
        }
        failure(source, "살아 있는 아틀란티스 타워가 필요합니다.");
        return 0;
    }

    private static int debugPlantVfx(
            CommandSourceStack source,
            SemionGameManager gameManager
    ) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        SemionGame game = playableGame(source, gameManager);
        PlayerLane lane = game == null ? null : game.playerLane(player.getUUID()).orElse(null);
        if (lane != null) {
            for (Tower tower : lane.towers()) {
                if (!tower.type().id().equals(PlantTowers.T3_PODZOL_PITCHER_TOWER.id())
                        || !(tower instanceof EntityBackedTower backed)
                        || backed.entityId().isEmpty()) {
                    continue;
                }
                if (lane.arenaWorld().getEntity(backed.entityId().getAsInt())
                        instanceof kim.biryeong.semiontd.entity.tower.SemionTowerEntity towerEntity
                        && towerEntity.isAlive()) {
                    PlantVfx.showDebug(towerEntity, player);
                    success(source, "식물 물병 포격 VFX를 재생했습니다.");
                    return 1;
                }
            }
        }
        failure(source, "살아 있는 물병 식물 타워가 필요합니다.");
        return 0;
    }

    private static int debugFrostVfx(
            CommandSourceStack source,
            SemionGameManager gameManager,
            String kind
    ) throws CommandSyntaxException {
        SemionGame game = playableGame(source, gameManager);
        PlayerLane lane = game == null
                ? null
                : game.playerLane(source.getPlayerOrException().getUUID()).orElse(null);
        if (lane != null) {
            if ("full_operation".equals(kind) && FrostFullOperationService.showFullOperationVfx(lane)) {
                success(source, "혹한 full_operation VFX를 재생했습니다.");
                return 1;
            }
            for (Tower tower : lane.towers()) {
                boolean shown = "wave".equals(kind) && tower instanceof FrostCoolingTower cooling
                        ? cooling.showDebugVfx(lane)
                        : "aura".equals(kind) && tower instanceof FrostEruptionCoolingTower eruption
                        && eruption.showDebugVfx(lane);
                if (shown) {
                    success(source, "혹한 " + kind + " VFX를 재생했습니다.");
                    return 1;
                }
            }
        }
        failure(source, "살아 있는 혹한 냉각 장치가 필요합니다.");
        return 0;
    }

    private static int debugFutureAgencyVfx(
            CommandSourceStack source,
            SemionGameManager gameManager,
            boolean suppression
    ) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        SemionGame game = playableGame(source, gameManager);
        PlayerLane lane = game == null ? null : game.playerLane(player.getUUID()).orElse(null);
        if (lane != null) {
            for (Tower tower : lane.towers()) {
                if (!FutureAgencyTowers.isFutureAgencyTower(tower.type()) || !(tower instanceof EntityBackedTower backed)
                        || backed.entityId().isEmpty()) continue;
                var entity = lane.arenaWorld().getEntity(backed.entityId().getAsInt());
                if (!(entity instanceof kim.biryeong.semiontd.entity.tower.SemionTowerEntity towerEntity)
                        || !towerEntity.isAlive()) continue;
                if (suppression) {
                    TowerVfxService.showAreaEffect(towerEntity,
                            AreaEffectIds.tower(tower, "future_suppression"), AreaVfxStyles.DEBUFF,
                            towerEntity.position(), 2.5, List.of(), 0, 0, 0);
                } else {
                    TowerVfxService.showTranscendence(List.of(towerEntity));
                }
                success(source, "미래기관 " + (suppression ? "suppression" : "carry") + " VFX를 재생했습니다.");
                return 1;
            }
        }
        failure(source, "살아 있는 미래기관 타워가 필요합니다.");
        return 0;
    }

    private static int debugQueenVfx(
            CommandSourceStack source,
            SemionGameManager gameManager,
            boolean giant
    ) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        SemionGame game = playableGame(source, gameManager);
        PlayerLane lane = game == null ? null : game.playerLane(player.getUUID()).orElse(null);
        if (lane != null) {
            for (Tower tower : lane.towers()) {
                if (!AdvTowers.roleOf(tower.type()).id().equals(QueenTowers.QUEEN.id()) || !(tower instanceof EntityBackedTower backed)
                        || backed.entityId().isEmpty()) continue;
                var entity = lane.arenaWorld().getEntity(backed.entityId().getAsInt());
                if (!(entity instanceof kim.biryeong.semiontd.entity.tower.SemionTowerEntity towerEntity)
                        || !towerEntity.isAlive()) continue;
                TowerVfxService.showAreaEffect(
                        towerEntity,
                        AreaEffectIds.tower(tower, giant ? "queen_giant_debug" : "queen_shrink_debug"),
                        giant ? AreaVfxStyles.PULSE : AreaVfxStyles.DEBUFF,
                        towerEntity.position().add(0.0, 0.08, 0.0),
                        giant ? QueenBalance.rules(tower.type()).giantContactRadius() : 3.0,
                        List.of(), 1, 1, 0
                );
                success(source, "붉은 여왕 " + (giant ? "giant" : "shrink") + " VFX를 재생했습니다.");
                return 1;
            }
        }
        failure(source, "살아 있는 붉은 여왕 타워가 필요합니다.");
        return 0;
    }

    private static int debugEngineerVfx(
            CommandSourceStack source,
            SemionGameManager gameManager,
            boolean tnt
    ) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        SemionGame game = playableGame(source, gameManager);
        PlayerLane lane = game == null ? null : game.playerLane(player.getUUID()).orElse(null);
        if (lane != null) {
            for (Tower tower : lane.towers()) {
                if (tower instanceof EngineerTrapTower trap && trap.showDebugVfx(lane, tnt)) {
                    success(source, "기술자 " + (tnt ? "TNT" : "전력") + " VFX를 재생했습니다.");
                    return 1;
                }
            }
        }
        failure(source, tnt ? "살아 있는 기술자 TNT 함정이 필요합니다." : "살아 있는 기술자 함정이 필요합니다.");
        return 0;
    }

    private static int debugMageVfx(
            CommandSourceStack source,
            SemionGameManager gameManager,
            boolean prophecy
    ) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        SemionGame game = playableGame(source, gameManager);
        PlayerLane lane = game == null ? null : game.playerLane(player.getUUID()).orElse(null);
        if (lane == null) {
            failure(source, "마도사 VFX를 재생할 샌드박스 또는 경기 라인이 없습니다.");
            return 0;
        }
        for (Tower tower : lane.towers()) {
            if ((prophecy && !(tower instanceof MageProphetTower))
                    || (!prophecy && !(tower instanceof MageWizardTower))
                    || !(tower instanceof EntityBackedTower backed)
                    || backed.entityId().isEmpty()) {
                continue;
            }
            var entity = lane.arenaWorld().getEntity(backed.entityId().getAsInt());
            if (!(entity instanceof kim.biryeong.semiontd.entity.tower.SemionTowerEntity towerEntity)
                    || !towerEntity.isAlive()) {
                continue;
            }
            var impact = towerEntity.position().add(4.0, 0.5, 0.0);
            if (prophecy) {
                TowerVfxService.showProphecyLightning(towerEntity, impact);
            } else {
                TowerVfxService.showSecondaryAttack(towerEntity, impact);
            }
            success(source, "마도사 " + (prophecy ? "예언" : "주문") + " VFX를 재생했습니다.");
            return 1;
        }
        failure(source, "살아 있는 " + (prophecy ? "예언가" : "마법사") + " 타워가 필요합니다.");
        return 0;
    }

    private static int debugInsectVfx(
            CommandSourceStack source,
            SemionGameManager gameManager,
            String kind
    ) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        SemionGame game = playableGame(source, gameManager);
        PlayerLane lane = game == null ? null : game.playerLane(player.getUUID()).orElse(null);
        if (lane != null) {
            for (Tower tower : lane.towers()) {
                boolean shown = switch (kind) {
                    case "revive" -> tower instanceof InsectUnitTower unit && unit.showDebugRevivalVfx(lane);
                    case "explosion" -> tower instanceof InsectUnitTower unit && unit.showDebugExplosionVfx(lane);
                    default -> tower instanceof InsectSpawnerTower spawner && spawner.showDebugRadiusVfx(lane);
                };
                if (shown) {
                    success(source, "벌레 " + kind + " VFX를 재생했습니다.");
                    return 1;
                }
            }
        }
        failure(source, switch (kind) {
            case "revive" -> "살아 있고 스포너에 연결된 벌레 타워가 필요합니다.";
            case "explosion" -> "살아 있는 벌레 타워가 필요합니다.";
            default -> "살아 있는 벌레 스포너가 필요합니다.";
        });
        return 0;
    }

    private static int debugThunderVfx(
            CommandSourceStack source,
            SemionGameManager gameManager,
            ThunderVfx.DebugKind kind
    ) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        SemionGame game = playableGame(source, gameManager);
        PlayerLane lane = game == null ? null : game.playerLane(player.getUUID()).orElse(null);
        TowerType requiredType = kind == ThunderVfx.DebugKind.ARC
                ? ThunderTowers.SQUIRREL_T3
                : ThunderTowers.ARMADILLO_EARTH;
        if (lane != null) {
            for (Tower tower : lane.towers()) {
                if (!tower.type().id().equals(requiredType.id())
                        || !(tower instanceof EntityBackedTower backed)
                        || backed.entityId().isEmpty()) {
                    continue;
                }
                var entity = lane.arenaWorld().getEntity(backed.entityId().getAsInt());
                if (entity instanceof kim.biryeong.semiontd.entity.tower.SemionTowerEntity towerEntity
                        && towerEntity.isAlive()) {
                    ThunderVfx.showDebug(towerEntity, kind);
                    success(source, "람쥐썬더 " + kind.name().toLowerCase(java.util.Locale.ROOT) + " VFX를 재생했습니다.");
                    return 1;
                }
            }
        }
        failure(source, "살아 있는 " + requiredType.displayName() + " 타워가 필요합니다.");
        return 0;
    }

    private static int debugSuccubusVfx(
            CommandSourceStack source,
            SuccubusVfx.DebugKind kind
    ) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        SuccubusVfx.showDebug(player, kind);
        success(source, "서큐버스 " + kind.name().toLowerCase(java.util.Locale.ROOT) + " VFX를 재생했습니다.");
        return 1;
    }

    private static int debugBodyVfx(
            CommandSourceStack source,
            SemionGameManager gameManager,
            BodyTowers.Role role
    ) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        SemionGame game = playableGame(source, gameManager);
        PlayerLane lane = game == null ? null : game.playerLane(player.getUUID()).orElse(null);
        if (lane != null) {
            for (Tower tower : lane.towers()) {
                if (BodyTowers.roleOf(tower.type()) != role
                        || !(tower instanceof EntityBackedTower backed)
                        || backed.entityId().isEmpty()) {
                    continue;
                }
                var entity = lane.arenaWorld().getEntity(backed.entityId().getAsInt());
                if (entity instanceof kim.biryeong.semiontd.entity.tower.SemionTowerEntity towerEntity
                        && towerEntity.isAlive()) {
                    if (role == BodyTowers.Role.HEART) {
                        TowerVfxService.showBodyHeartbeat(towerEntity);
                    } else {
                        TowerVfxService.showBodyEyeLaser(towerEntity, new Vec3(0.0, 0.0, 1.0), tower.type().range());
                    }
                    success(source, "신체 " + role.name().toLowerCase(java.util.Locale.ROOT) + " VFX를 재생했습니다.");
                    return 1;
                }
            }
        }
        failure(source, "살아 있는 신체 " + role.name().toLowerCase(java.util.Locale.ROOT) + " 타워가 필요합니다.");
        return 0;
    }

    private static int debugPetHealVfx(
            CommandSourceStack source,
            SemionGameManager gameManager
    ) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        SemionGame game = playableGame(source, gameManager);
        PlayerLane lane = game == null ? null : game.playerLane(player.getUUID()).orElse(null);
        if (!tryShowPetHealVfx(lane)) {
            failure(source, "같은 마당의 살아 있는 새와 반려동물이 필요합니다.");
            return 0;
        }
        success(source, "펫 heal VFX를 재생했습니다.");
        return 1;
    }

    static boolean tryShowPetHealVfx(PlayerLane lane) {
        PetTower bird = lane == null ? null : lane.towers().stream()
                .filter(PetTower.class::isInstance)
                .map(PetTower.class::cast)
                .filter(pet -> pet.role() == PetRole.BIRD && pet.health() > 0.0)
                .findFirst()
                .orElse(null);
        PetTower patient = bird == null ? null : lane.towers().stream()
                .filter(PetTower.class::isInstance)
                .map(PetTower.class::cast)
                .filter(pet -> pet != bird && pet.isCompanion() && pet.health() > 0.0)
                .filter(pet -> bird.loyalOwnerPosition() != null
                        && bird.loyalOwnerPosition().equals(pet.loyalOwnerPosition()))
                .findFirst()
                .orElse(null);
        var sourceEntity = bird == null ? null : bird.runtimeEntity(lane).orElse(null);
        var targetEntity = patient == null ? null : patient.runtimeEntity(lane).orElse(null);
        if (sourceEntity == null || targetEntity == null || !sourceEntity.isAlive() || !targetEntity.isAlive()) {
            return false;
        }
        TowerVfxService.showPetHeal(sourceEntity, targetEntity);
        return true;
    }

    private static int debugDeveloperVfx(
            CommandSourceStack source,
            SemionGameManager gameManager,
            DeveloperVfx.DebugKind kind
    ) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        SemionGame game = playableGame(source, gameManager);
        PlayerLane lane = game == null ? null : game.playerLane(player.getUUID()).orElse(null);
        List<DeveloperTower> towers = lane == null ? List.of() : lane.towers().stream()
                .filter(DeveloperTower.class::isInstance)
                .map(DeveloperTower.class::cast)
                .toList();
        if (!DeveloperVfx.showDebug(towers, kind)) {
            failure(source, kind == DeveloperVfx.DebugKind.REPRODUCE
                    ? "살아 있는 개발자 타워가 2개 필요합니다."
                    : "살아 있는 개발자 타워가 필요합니다.");
            return 0;
        }
        success(source, "개발자 " + kind.name().toLowerCase(java.util.Locale.ROOT) + " VFX를 재생했습니다.");
        return 1;
    }

    private static int debugArmyVfx(
            CommandSourceStack source,
            SemionGameManager gameManager,
            ArmyTower.DebugVfx kind
    ) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        SemionGame game = playableGame(source, gameManager);
        PlayerLane lane = game == null ? null : game.playerLane(player.getUUID()).orElse(null);
        if (lane != null) {
            for (Tower tower : lane.towers()) {
                if (tower instanceof ArmyTower army && army.showDebugVfx(lane, kind)) {
                    success(source, "군대 " + kind.name().toLowerCase(java.util.Locale.ROOT) + " VFX를 재생했습니다.");
                    return 1;
                }
            }
        }
        failure(source, kind == ArmyTower.DebugVfx.BARRAGE
                ? "살아 있는 군대 포병 타워가 필요합니다."
                : "살아 있는 군대 타워가 필요합니다.");
        return 0;
    }

    private static int debugDemonLordVfx(
            CommandSourceStack source,
            SemionGameManager gameManager,
            String skillKey
    ) throws CommandSyntaxException {
        DemonLordSkill skill = DemonLordSkill.fromKey(skillKey);
        if (skill == null) {
            failure(source, "알 수 없는 마왕 스킬입니다: " + skillKey);
            return 0;
        }
        ServerPlayer player = source.getPlayerOrException();
        SemionGame game = playableGame(source, gameManager);
        PlayerLane lane = game == null ? null : game.playerLane(player.getUUID()).orElse(null);
        if (lane != null) {
            for (var altar : DemonLordService.orderedAltars(lane, player.getUUID())) {
                if (altar.skill() == skill && DemonLordVfx.showDebug(altar, lane, player.position())) {
                    success(source, "마왕 " + skill.displayName() + " VFX를 재생했습니다.");
                    return 1;
                }
            }
        }
        failure(source, "해당 스킬을 [스킬 배정]에서 슬롯에 넣어야 합니다.");
        return 0;
    }

    private static int debugOceanSupplyVfx(CommandSourceStack source) throws CommandSyntaxException {
        OceanVfx.showWaterSupplyDebug(source.getPlayerOrException());
        success(source, "물 공급 VFX를 재생했습니다.");
        return 1;
    }

    private static int debugOceanDehydratedVfx(CommandSourceStack source) throws CommandSyntaxException {
        OceanVfx.showDehydratedDebug(source.getPlayerOrException());
        success(source, "물 고갈 VFX를 재생했습니다.");
        return 1;
    }

    private static int debugAncientCityVfx(
            CommandSourceStack source,
            AncientCityVfx.DebugKind kind
    ) throws CommandSyntaxException {
        AncientCityVfx.showDebug(source.getPlayerOrException(), kind);
        success(source, "고대 도시 " + kind.name().toLowerCase(java.util.Locale.ROOT) + " VFX를 재생했습니다.");
        return 1;
    }

    private static int resetVfxStats(CommandSourceStack source) {
        TowerVfxService.resetStats();
        success(source, "VFX 통계를 초기화했습니다.");
        return 1;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> cosmeticCommand(
            String rootName,
            SemionGameManager gameManager,
            CosmeticService cosmeticService
    ) {
        return literal(rootName)
                .executes(context -> openCosmeticShop(context.getSource(), cosmeticService))
                .then(literal("points")
                        .requires(source -> source.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER))
                        .then(literal("give")
                                .then(argument("player", GameProfileArgument.gameProfile())
                                        .then(argument("amount", LongArgumentType.longArg(1))
                                                .executes(context -> withProfiles(context, gameManager, profiles ->
                                                        grantCosmeticPoints(context.getSource(), gameManager, profiles,
                                                                LongArgumentType.getLong(context, "amount"))))))))
                .then(literal("add")
                        .requires(source -> source.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER))
                        .then(argument("id", StringArgumentType.word())
                                .then(argument("price", LongArgumentType.longArg(0))
                                        .executes(context -> addCosmetic(
                                                context.getSource(),
                                                cosmeticService,
                                                StringArgumentType.getString(context, "id"),
                                                LongArgumentType.getLong(context, "price")
                                        ))
                                        .then(argument("slot", StringArgumentType.word())
                                                .suggests((context, builder) -> SharedSuggestionProvider.suggest(
                                                        List.of("head", "offhand"), builder
                                                ))
                                                .executes(context -> addCosmetic(
                                                        context.getSource(),
                                                        cosmeticService,
                                                        StringArgumentType.getString(context, "id"),
                                                        LongArgumentType.getLong(context, "price"),
                                                        StringArgumentType.getString(context, "slot")
                                                ))))))
                .then(literal("update")
                        .requires(source -> source.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER))
                        .then(argument("id", StringArgumentType.word())
                                .suggests((context, builder) -> SharedSuggestionProvider.suggest(
                                        cosmeticService.entries().stream().map(CosmeticCatalog.Entry::id),
                                        builder
                                ))
                                .then(argument("price", LongArgumentType.longArg(0))
                                        .executes(context -> updateCosmetic(
                                                context.getSource(),
                                                cosmeticService,
                                                StringArgumentType.getString(context, "id"),
                                                LongArgumentType.getLong(context, "price")
                                        ))
                                        .then(argument("slot", StringArgumentType.word())
                                                .suggests((context, builder) -> SharedSuggestionProvider.suggest(
                                                        List.of("head", "offhand"), builder
                                                ))
                                                .executes(context -> updateCosmetic(
                                                        context.getSource(),
                                                        cosmeticService,
                                                        StringArgumentType.getString(context, "id"),
                                                        LongArgumentType.getLong(context, "price"),
                                                        StringArgumentType.getString(context, "slot")
                                                ))))))
                .then(literal("remove")
                        .requires(source -> source.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER))
                        .then(argument("id", StringArgumentType.word())
                                .suggests((context, builder) -> SharedSuggestionProvider.suggest(
                                        cosmeticService.entries().stream().map(CosmeticCatalog.Entry::id),
                                        builder
                                ))
                                .executes(context -> removeCosmetic(
                                        context.getSource(),
                                        cosmeticService,
                                        StringArgumentType.getString(context, "id")
                                ))))
                .then(literal("list")
                        .requires(source -> source.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER))
                        .executes(context -> listCosmetics(context.getSource(), cosmeticService)))
                .then(literal("reload")
                        .requires(source -> source.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER))
                        .executes(context -> reloadCosmetics(context.getSource(), cosmeticService)));
    }

    private static int grantCosmeticPoints(
            CommandSourceStack source,
            SemionGameManager gameManager,
            Collection<NameAndId> targets,
            long amount
    ) {
        if (targets.size() != 1) {
            failure(source, "치장 포인트는 한 번에 한 플레이어에게만 지급할 수 있습니다.");
            return 0;
        }
        NameAndId target = targets.iterator().next();
        String targetName = target.name() == null || target.name().isBlank()
                ? target.id().toString()
                : target.name();
        gameManager.grantCosmeticCurrency(source.getServer(), target.id(), targetName, amount).whenComplete((updated, error) -> {
            if (error != null || updated.isEmpty()) {
                failure(source, "치장 포인트를 저장하지 못했거나 보유량 최대치를 초과했습니다.");
                return;
            }
            String feedback = targetName + "에게 치장 포인트 " + amount
                    + "개를 지급했습니다. 현재 포인트=" + updated.get().cosmeticCurrency();
            source.sendSuccess(() -> SemionText.prefixedPlain(feedback), true);
        });
        return 1;
    }

    private static int openCosmeticShop(CommandSourceStack source, CosmeticService cosmeticService) throws CommandSyntaxException {
        cosmeticService.openShop(source.getPlayerOrException());
        return 1;
    }

    private static int addCosmetic(
            CommandSourceStack source,
            CosmeticService cosmeticService,
            String id,
            long price
    ) throws CommandSyntaxException {
        return addCosmetic(source, cosmeticService, id, price, EquipmentSlot.HEAD);
    }

    private static int addCosmetic(
            CommandSourceStack source,
            CosmeticService cosmeticService,
            String id,
            long price,
            String slotName
    ) throws CommandSyntaxException {
        EquipmentSlot slot = cosmeticSlot(slotName);
        if (slot == null) {
            failure(source, "슬롯은 head 또는 offhand여야 합니다.");
            return 0;
        }
        return addCosmetic(source, cosmeticService, id, price, slot);
    }

    private static int addCosmetic(
            CommandSourceStack source,
            CosmeticService cosmeticService,
            String id,
            long price,
            EquipmentSlot slot
    ) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        if (player.getMainHandItem().isEmpty()) {
            failure(source, "주 손에 등록할 치장 아이템을 들어 주세요.");
            return 0;
        }
        var server = source.getServer();
        cosmeticService.edit(server, draft -> draft.add(server.registryAccess(), id, price, slot, player.getMainHandItem()))
                .thenAccept(result -> {
                    if (result != CosmeticCatalog.MutationResult.SUCCESS) {
                        cosmeticMutationFailure(source, result, true);
                        return;
                    }
                    success(source, "치장 아이템 '" + id + "'을(를) " + price + " 포인트, "
                            + CosmeticItemSupport.slotName(slot) + " 슬롯으로 등록했습니다.");
                });
        return 1;
    }

    private static int updateCosmetic(
            CommandSourceStack source,
            CosmeticService cosmeticService,
            String id,
            long price
    ) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        if (player.getMainHandItem().isEmpty()) {
            failure(source, "주 손에 교체할 치장 아이템을 들어 주세요.");
            return 0;
        }
        var server = source.getServer();
        cosmeticService.edit(server, draft -> draft.update(server.registryAccess(), id, price, player.getMainHandItem()))
                .thenAccept(result -> {
                    if (result != CosmeticCatalog.MutationResult.SUCCESS) {
                        cosmeticMutationFailure(source, result, false);
                        return;
                    }
                    cosmeticService.syncUpdatedEntry(server, id, result);
                    success(source, "치장 아이템 '" + id + "'의 아이템과 가격을 갱신했습니다.");
                });
        return 1;
    }

    private static int updateCosmetic(
            CommandSourceStack source,
            CosmeticService cosmeticService,
            String id,
            long price,
            String slotName
    ) throws CommandSyntaxException {
        EquipmentSlot slot = cosmeticSlot(slotName);
        if (slot == null) {
            failure(source, "슬롯은 head 또는 offhand여야 합니다.");
            return 0;
        }
        ServerPlayer player = source.getPlayerOrException();
        if (player.getMainHandItem().isEmpty()) {
            failure(source, "주 손에 교체할 치장 아이템을 들어 주세요.");
            return 0;
        }
        var server = source.getServer();
        cosmeticService.edit(server, draft -> draft.update(server.registryAccess(), id, price, slot, player.getMainHandItem()))
                .thenAccept(result -> {
                    if (result != CosmeticCatalog.MutationResult.SUCCESS) {
                        cosmeticMutationFailure(source, result, false);
                        return;
                    }
                    cosmeticService.syncUpdatedEntry(server, id, result);
                    success(source, "치장 아이템 '" + id + "'의 아이템, 가격, 착용 슬롯을 갱신했습니다.");
                });
        return 1;
    }

    private static EquipmentSlot cosmeticSlot(String name) {
        return switch (name) {
            case "head" -> EquipmentSlot.HEAD;
            case "offhand" -> EquipmentSlot.OFFHAND;
            default -> null;
        };
    }

    private static int removeCosmetic(CommandSourceStack source, CosmeticService cosmeticService, String id) {
        cosmeticService.remove(source.getServer(), id).thenAccept(result -> {
            if (result.catalogResult() != CosmeticCatalog.MutationResult.SUCCESS) {
                cosmeticMutationFailure(source, result.catalogResult(), false);
            } else if (!result.profilesSaved()) {
                failure(source, "목록에서는 제거했지만 일부 착용 선택을 저장하지 못했습니다.");
            } else {
                success(source, "치장 아이템 '" + id + "'을(를) 판매 목록에서 제거했습니다.");
            }
        });
        return 1;
    }

    private static int listCosmetics(CommandSourceStack source, CosmeticService cosmeticService) {
        List<CosmeticCatalog.Entry> entries = cosmeticService.entries();
        if (entries.isEmpty()) {
            success(source, "등록된 치장 아이템이 없습니다.");
            return 1;
        }
        success(source, "치장 아이템 " + entries.size() + "개:");
        for (CosmeticCatalog.Entry entry : entries) {
            source.sendSuccess(() -> Component.literal("- " + entry.id() + ": " + entry.price()
                    + " [" + entry.slot().getSerializedName() + "]"), false);
        }
        return entries.size();
    }

    private static int reloadCosmetics(CommandSourceStack source, CosmeticService cosmeticService) {
        cosmeticService.reloadAsync(source.getServer()).whenComplete((loaded, error) -> {
            if (error != null || !loaded) {
                failure(source, "치장 목록을 다시 불러오지 못했습니다. 기존 목록을 유지합니다.");
                return;
            }
            success(source, "치장 목록을 다시 불러왔습니다. 등록 상품: " + cosmeticService.entries().size() + "개");
        });
        return 1;
    }

    private static int cosmeticMutationFailure(
            CommandSourceStack source,
            CosmeticCatalog.MutationResult result,
            boolean adding
    ) {
        String message = switch (result) {
            case DUPLICATE -> "이미 같은 ID의 치장 아이템이 있습니다.";
            case MISSING -> "해당 ID의 치장 아이템이 없습니다.";
            case INVALID -> "주 손 아이템은 지정한 슬롯에 착용 가능한 아이템이어야 합니다.";
            case SAVE_FAILED -> "치장 목록을 저장하지 못해 변경을 취소했습니다.";
            case UNAVAILABLE -> "치장 목록을 불러오지 못해 변경할 수 없습니다.";
            default -> adding ? "치장 아이템을 등록하지 못했습니다." : "치장 아이템을 변경하지 못했습니다.";
        };
        failure(source, message);
        return 0;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> skyboxCommand(
            String name,
            SemionSkyboxService skyboxService
    ) {
        return literal(name)
                .executes(context -> listSkyboxes(context.getSource(), skyboxService))
                .then(literal("off")
                        .executes(context -> selectSkybox(
                                context.getSource(),
                                skyboxService,
                                SemionSkyboxService.OFF_SELECTION
                        )))
                .then(argument("id", StringArgumentType.word())
                        .suggests((context, builder) -> SharedSuggestionProvider.suggest(
                                skyboxService.availableSkyboxes().stream().map(SemionSkybox::id),
                                builder
                        ))
                        .executes(context -> selectSkybox(
                                context.getSource(),
                                skyboxService,
                                StringArgumentType.getString(context, "id")
                        )));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> tipCommand(
            String name,
            SemionGameManager gameManager,
            SemionTipService tipService
    ) {
        return literal(name)
                .executes(context -> tipStatus(context.getSource(), gameManager, tipService))
                .then(literal("on")
                        .executes(context -> setTipsEnabled(context.getSource(), tipService, true)))
                .then(literal("off")
                        .executes(context -> setTipsEnabled(context.getSource(), tipService, false)));
    }

    private static int augment(CommandSourceStack source, SemionGameManager gameManager, String input)
            throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        SemionGame game = playableGame(source, gameManager);
        if (game == null) {
            failure(source, "참여 중인 경기가 없습니다.");
            return 0;
        }
        return game.augmentService().handle(game, player, input, source.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> traitCommand(
            String name,
            SemionGameManager gameManager
    ) {
        return literal(name)
                .executes(context -> traitDialog(context.getSource(), gameManager))
                .then(literal("ui")
                        .executes(context -> traitDialog(context.getSource(), gameManager))
                        .then(argument("slot", StringArgumentType.word())
                                .executes(context -> traitDialog(
                                        context.getSource(),
                                        gameManager,
                                        StringArgumentType.getString(context, "slot")
                                ))))
                .then(literal("current")
                        .executes(context -> currentTrait(context.getSource(), gameManager)))
                .then(literal("list")
                        .executes(context -> listTraits(context.getSource(), gameManager)))
                .then(literal("select")
                        .then(argument("slot", StringArgumentType.word())
                                .then(argument("id", StringArgumentType.string())
                                        .executes(context -> selectTrait(
                                                context.getSource(),
                                                gameManager,
                                                StringArgumentType.getString(context, "slot"),
                                                StringArgumentType.getString(context, "id")
                                        )))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> sandboxCommand(
            String name,
            SemionGameManager gameManager
    ) {
        return literal(name)
                .executes(context -> startSandbox(context.getSource(), gameManager))
                .then(literal("start")
                        .executes(context -> startSandbox(context.getSource(), gameManager)))
                .then(literal("reset")
                        .executes(context -> resetSandbox(context.getSource(), gameManager)))
                .then(literal("leave")
                        .executes(context -> leaveSandbox(context.getSource(), gameManager)))
                .then(literal("round")
                        .then(argument("round", IntegerArgumentType.integer(1))
                                .executes(context -> moveSandboxRound(
                                        context.getSource(),
                                        gameManager,
                                        IntegerArgumentType.getInteger(context, "round")
                                ))))
                .then(literal("spectate")
                        .then(argument("player", EntityArgument.player())
                                .executes(context -> spectateSandbox(
                                        context.getSource(),
                                        gameManager,
                                        EntityArgument.getPlayer(context, "player")
                                ))))
                .then(sandboxCurrencyCommand("give", gameManager))
                .then(sandboxCurrencyCommand("money", gameManager));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> tutorialCommand(SemionGameManager gameManager) {
        return literal("튜토리얼")
                .executes(context -> tutorial(context.getSource(), gameManager, false))
                .then(literal("상태")
                        .executes(context -> tutorialStatus(context.getSource(), gameManager)))
                .then(literal("완료")
                        .executes(context -> completeTutorial(context.getSource(), gameManager)))
                .then(literal("다시")
                        .executes(context -> tutorial(context.getSource(), gameManager, true)))
                .then(literal("종료")
                        .executes(context -> leaveTutorial(context.getSource(), gameManager)));
    }

    private static int createGame(CommandSourceStack source, SemionGameManager gameManager) {
        try {
            gameManager.createGame(source.getServer());
            success(source, "로비와 아레나를 생성했습니다.");
            return 1;
        } catch (ArenaLoadException exception) {
            failure(source, "아레나 생성 실패: " + exception.getMessage());
            return 0;
        }
    }

    private static int resetGame(CommandSourceStack source, SemionGameManager gameManager, String actionLabel) {
        try {
            boolean hadActiveGame = gameManager.resetToLobby(source.getServer());
            String suffix = hadActiveGame ? "" : " 진행 중인 게임은 없었습니다.";
            success(source, "게임을 " + actionLabel + "하고 모두 로비로 이동했습니다." + suffix);
            return 1;
        } catch (ArenaLoadException exception) {
            failure(source, "로비 이동 실패: " + exception.getMessage());
            return 0;
        } catch (RuntimeException exception) {
            SemionTd.LOGGER.error("Unexpected Semion TD lobby reset failure.", exception);
            failure(source, "로비 이동 중 예기치 못한 오류가 발생했습니다: " + exception.getMessage());
            return 0;
        }
    }

    private static int startGame(CommandSourceStack source, SemionGameManager gameManager) {
        SemionGame game = activeWaitingGame(source, gameManager, "start");
        if (game == null) {
            return 0;
        }

        Optional<ParticipantSelectionPlan> plan = buildSelectionPlan(source, gameManager, game);
        if (plan.isEmpty()) {
            failure(source, "현재 게임 모드로 시작할 준비 완료 인원이 부족합니다.");
            return 0;
        }

        SemionGameManager.StartCountdownResult countdownResult = gameManager.scheduleStart(source.getServer(), plan.get());
        if (countdownResult != SemionGameManager.StartCountdownResult.SCHEDULED) {
            failure(source, startCountdownFailureMessage(countdownResult));
            return 0;
        }

        applyPlanToVanillaTeams(source, plan.get());
        assignUnreadyPlayersToSpectatorTeam(source, game, plan.get());
        String lobbyLoaded = gameManager.lobbyWorld().isPresent() ? ", lobbyLoaded=true" : ", lobbyLoaded=false";
        String startStage = gameManager.traitSelectionActive()
                ? "특성 선택 단계를 시작했습니다."
                : "시작 카운트다운을 시작했습니다.";
        success(source, startStage + " 참가자="
                + plan.get().activePlayerCount()
                + ", 팀=" + plan.get().activeTeamCount()
                + ", 구성=" + plan.get().compositionSummary()
                + ", 관전자=" + plan.get().spectatorCount()
                + ", 준비=" + game.readyPlayerCount()
                + ", 모드=" + gameManager.matchMode()
                + (gameManager.traitSelectionActive()
                ? ", 선택시간=" + gameManager.traitSelectionSecondsRemaining() + "초"
                : "")
                + lobbyLoaded);
        return 1;
    }

    private static int reloadConfigs(CommandSourceStack source, SemionGameManager gameManager) {
        gameManager.reloadConfigs(source.getServer()).whenComplete((result, error) -> {
            if (error != null) {
                SemionTd.LOGGER.error("Unexpected Semion TD config reload failure.", error);
                failure(source, "컨픽 리로드 중 오류가 발생했습니다: " + error.getMessage());
            } else if (!result.reloaded()) {
                failure(source, "설정 경로를 찾지 못해 리로드하지 못했습니다.");
            } else {
                String activeGameText = result.activeGameUpdated()
                        ? "진행 중인 게임의 경제/웨이브 설정도 즉시 반영했습니다."
                        : "진행 중인 게임은 없습니다.";
                success(source, "컨픽을 다시 불러왔습니다. " + activeGameText + " 타워 카탈로그는 즉시 갱신되며, 맵 설정은 다음 게임 생성부터 적용됩니다.");
            }
        });
        return 1;
    }

    private record ResourceLibraries(SemionMusicLibrary music, SemionSkyboxLibrary skyboxes) {}

    private static int reloadResourcePackAssets(
            CommandSourceStack source,
            SemionGameManager gameManager,
            SemionSkyboxService skyboxService,
            SemionMusicService musicService,
            Path configDir
    ) {
        var server = source.getServer();
        gameManager.storageTask(server, () -> new ResourceLibraries(
                SemionMusicLibrary.load(configDir.resolve("music"), SemionTd.LOGGER),
                SemionSkyboxLibrary.load(configDir.resolve("skyboxes"), SemionTd.LOGGER)
        )).thenAccept(assets -> {
            musicService.replaceLibrary(server, assets.music());
            skyboxService.replaceLibrary(assets.skyboxes());
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "polymer generate-pack reload");
            success(source, "스카이박스 " + assets.skyboxes().skyboxes().size()
                    + "개와 음악 " + assets.music().tracks().size()
                    + "개를 다시 읽었습니다. 생성팩 재생성과 접속자 재전송을 시작합니다.");
        }).exceptionally(error -> {
            SemionTd.LOGGER.error("Unexpected Semion TD resource-pack asset reload failure.", error);
            failure(source, "스카이박스/음악 리로드 중 오류가 발생했습니다: " + error.getMessage());
            return null;
        });
        return 1;
    }

    private static int autojoin(CommandSourceStack source, SemionGameManager gameManager) {
        SemionGame game = activeWaitingGame(source, gameManager, "autojoin");
        if (game == null) {
            return 0;
        }

        Optional<ParticipantSelectionPlan> plan = buildSelectionPlan(source, gameManager, game);
        if (plan.isEmpty()) {
            failure(source, "현재 게임 모드로 팀을 배정할 준비 완료 인원이 부족합니다.");
            return 0;
        }

        applyPlanToVanillaTeams(source, plan.get());
        String lobbyLoaded = gameManager.lobbyWorld().isPresent() ? ", lobbyLoaded=true" : ", lobbyLoaded=false";
        success(source, "다음 시작을 위한 팀을 배정했습니다. 참가자="
                + plan.get().activePlayerCount()
                + ", 팀=" + plan.get().activeTeamCount()
                + ", 구성=" + plan.get().compositionSummary()
                + ", 관전자=" + plan.get().spectatorCount()
                + ", 준비=" + game.readyPlayerCount()
                + ", 모드=" + gameManager.matchMode()
                + lobbyLoaded);
        return plan.get().activePlayerCount();
    }

    private static int withProfiles(
            CommandContext<CommandSourceStack> context,
            SemionGameManager gameManager,
            ToIntFunction<Collection<NameAndId>> action
    ) throws CommandSyntaxException {
        // Selectors access the live world. The vanilla literal path can call Mojang and write usercache.json.
        if (context.getArgument("player", GameProfileArgument.Result.class) instanceof GameProfileArgument.SelectorResult) {
            return action.applyAsInt(GameProfileArgument.getGameProfiles(context, "player"));
        }
        String name = context.getNodes().stream().filter(node -> node.getNode().getName().equals("player"))
                .findFirst().orElseThrow().getRange().get(context.getInput());
        CommandSourceStack source = context.getSource();
        var server = source.getServer();
        ServerPlayer online = server.getPlayerList().getPlayerByName(name);
        if (online != null) {
            return action.applyAsInt(List.of(new NameAndId(online.getGameProfile())));
        }
        var resolver = server.services().nameToIdCache();
        gameManager.lookup(server, () -> resolver.get(name)).orTimeout(10, TimeUnit.SECONDS)
                .whenCompleteAsync((result, error) -> {
                    if (source.getEntity() instanceof ServerPlayer player && server.getPlayerList().getPlayer(player.getUUID()) != player) {
                        return;
                    }
                    if (error != null || result.isEmpty()) {
                        failure(source, "플레이어를 조회하지 못했습니다: " + name);
                        return;
                    }
                    action.applyAsInt(List.of(result.get()));
                }, server);
        return 1;
    }

    private static int addPlayerLimitBypass(
            CommandSourceStack source,
            SemionGameManager gameManager,
            Collection<NameAndId> profiles
    ) {
        List<String> added = new ArrayList<>();
        List<String> existing = new ArrayList<>();
        for (NameAndId profile : profiles) {
            if (profile.id() == null) {
                continue;
            }
            String name = playerLimitBypassName(profile);
            if (gameManager.addPlayerLimitBypass(profile.id(), name)) {
                added.add(name);
            } else {
                existing.add(name);
            }
        }
        if (added.isEmpty() && existing.isEmpty()) {
            failure(source, "정원 초과 입장을 허용할 플레이어를 찾지 못했습니다.");
            return 0;
        }
        if (!added.isEmpty()) {
            success(source, "정원 초과 입장 허용 목록에 추가했습니다: " + String.join(", ", added));
            return added.size();
        }
        success(source, "이미 정원 초과 입장 허용 목록에 있습니다: " + String.join(", ", existing));
        return 1;
    }

    private static int removePlayerLimitBypass(
            CommandSourceStack source,
            SemionGameManager gameManager,
            Collection<NameAndId> profiles
    ) {
        List<String> removed = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        for (NameAndId profile : profiles) {
            if (profile.id() == null) {
                continue;
            }
            String name = playerLimitBypassName(profile);
            if (gameManager.removePlayerLimitBypass(profile.id())) {
                removed.add(name);
            } else {
                missing.add(name);
            }
        }
        if (removed.isEmpty() && missing.isEmpty()) {
            failure(source, "정원 초과 입장 허용 목록에서 제거할 플레이어를 찾지 못했습니다.");
            return 0;
        }
        if (!removed.isEmpty()) {
            success(source, "정원 초과 입장 허용 목록에서 제거했습니다: " + String.join(", ", removed));
            return removed.size();
        }
        success(source, "정원 초과 입장 허용 목록에 없습니다: " + String.join(", ", missing));
        return 1;
    }

    private static int listPlayerLimitBypasses(CommandSourceStack source, SemionGameManager gameManager) {
        Map<UUID, String> entries = gameManager.playerLimitBypasses();
        if (entries.isEmpty()) {
            success(source, "정원 초과 입장 허용 목록이 비어 있습니다.");
            return 1;
        }
        List<String> names = entries.entrySet().stream()
                .sorted(Comparator.comparing(Map.Entry::getValue, String.CASE_INSENSITIVE_ORDER))
                .map(entry -> entry.getValue() + " (" + entry.getKey() + ")")
                .toList();
        success(source, "정원 초과 입장 허용 목록: " + String.join(", ", names));
        return entries.size();
    }

    private static int listSkyboxes(CommandSourceStack source, SemionSkyboxService skyboxService)
            throws CommandSyntaxException {
        if (skyboxService.availableSkyboxes().isEmpty()) {
            failure(source, "등록된 스카이박스가 없습니다. config/semion-td/skyboxes/에 2:1 PNG를 추가한 뒤 /semiontd resourcepack reload를 실행하세요.");
            return 0;
        }
        ServerPlayer player = source.getPlayerOrException();
        String selected = skyboxService.selectedSkybox(player)
                .map(SemionSkybox::id)
                .orElse(SemionSkyboxService.OFF_SELECTION);
        String available = skyboxService.availableSkyboxes().stream()
                .map(skybox -> skybox.id() + " (" + skybox.displayName() + ")")
                .collect(java.util.stream.Collectors.joining(", "));
        success(source, "현재 스카이박스: " + selected + ". 사용 가능: " + available
                + ". 선택: /semiontd skybox <id>, 끄기: /semiontd skybox off");
        return skyboxService.availableSkyboxes().size();
    }

    private static int selectSkybox(
            CommandSourceStack source,
            SemionSkyboxService skyboxService,
            String skyboxId
    ) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        if (!skyboxService.select(player, skyboxId)) {
            failure(source, "알 수 없는 스카이박스입니다: " + skyboxId + ". /semiontd skybox를 확인하세요.");
            return 0;
        }
        if (SemionSkyboxService.OFF_SELECTION.equalsIgnoreCase(skyboxId)) {
            success(source, "개인 스카이박스를 껐습니다.");
        } else {
            success(source, "개인 스카이박스를 " + skyboxId + "(으)로 변경했습니다.");
        }
        return 1;
    }

    private static int tipStatus(
            CommandSourceStack source,
            SemionGameManager gameManager,
            SemionTipService tipService
    ) throws CommandSyntaxException {
        boolean personalEnabled = tipService.tipsEnabled(source.getPlayerOrException());
        String globalStatus = gameManager.tipConfig().enabled() ? "활성화" : "서버 설정에서 비활성화";
        success(source, "팁 수신=" + (personalEnabled ? "켜짐" : "꺼짐") + ", 전체 설정=" + globalStatus
                + ". 끄기: /semiontd tip off, 켜기: /semiontd tip on");
        return 1;
    }

    private static int setTipsEnabled(
            CommandSourceStack source,
            SemionTipService tipService,
            boolean enabled
    ) throws CommandSyntaxException {
        tipService.setTipsEnabled(source.getPlayerOrException(), enabled);
        success(source, enabled
                ? "팁을 켰습니다."
                : "팁을 껐습니다. 다시 받으려면 /semiontd tip on을 사용하세요.");
        return 1;
    }

    private static String playerLimitBypassName(NameAndId profile) {
        return profile.name() == null || profile.name().isBlank() ? profile.id().toString() : profile.name();
    }

    private static int ready(CommandSourceStack source, SemionGameManager gameManager) throws CommandSyntaxException {
        SemionGame game = activeWaitingGame(source, gameManager, "ready");
        if (game == null) {
            return 0;
        }

        ServerPlayer player = source.getPlayerOrException();
        if (!game.markReady(player.getUUID())) {
            failure(source, "준비 완료 처리에 실패했습니다.");
            return 0;
        }

        success(source, "준비 완료했습니다. 준비 인원=" + game.readyPlayerCount());
        return 1;
    }

    private static int lateJoin(CommandSourceStack source, SemionGameManager gameManager) throws CommandSyntaxException {
        SemionGameManager.LateJoinResult result = gameManager.requestLateJoin(
                source.getServer(),
                source.getPlayerOrException()
        );
        return switch (result) {
            case SELECTION_STARTED -> {
                success(source, "특성 선택을 시작했습니다. 30초 안에 선택하면 중도 참여합니다.");
                yield 1;
            }
            case JOINED -> 1;
            case NO_ACTIVE_GAME -> {
                failure(source, "진행 중인 게임이 없습니다.");
                yield 0;
            }
            case INVALID_GAME -> {
                failure(source, "진행 중인 일반 게임에서만 중도 참여할 수 있습니다.");
                yield 0;
            }
            case TOO_LATE -> {
                failure(source, "중도 참여는 5라운드까지만 가능합니다.");
                yield 0;
            }
            case ALREADY_PARTICIPANT -> {
                failure(source, "이미 이번 게임에 참가 중입니다.");
                yield 0;
            }
            case ALREADY_PENDING -> {
                failure(source, "이미 중도 참여 특성을 선택 중입니다. /특성으로 창을 다시 여세요.");
                yield 0;
            }
            case NO_SLOT -> {
                failure(source, "참가할 수 있는 팀에 빈자리가 없습니다.");
                yield 0;
            }
            case FAILED -> {
                failure(source, "중도 참여 처리에 실패했습니다.");
                yield 0;
            }
        };
    }

    private static int toggleDamageView(CommandSourceStack source, SemionGameManager gameManager) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        SemionGame game = playableGame(source, gameManager);
        if (game == null || game.playerLane(player.getUUID()).isEmpty()) {
            failure(source, "진행 중인 자신의 라운드에서만 피해량을 볼 수 있습니다.");
            return 0;
        }
        boolean enabled = gameManager.sidebarHudService().toggleDamageView(player.getUUID());
        success(source, enabled ? "피해량 사이드바를 켰습니다." : "기본 사이드바로 돌아갑니다.");
        return 1;
    }

    private static int requestMidLane(CommandSourceStack source, SemionGameManager gameManager) throws CommandSyntaxException {
        SemionGameManager.MidLanePreferenceResult result = gameManager.requestMidLane(
                source.getPlayerOrException().getUUID()
        );
        return switch (result) {
            case REQUESTED -> {
                success(source, "5번 라인(미드) 희망을 등록했습니다.");
                yield 1;
            }
            case ALREADY_REQUESTED -> {
                success(source, "이미 5번 라인(미드)을 희망했습니다.");
                yield 1;
            }
            case TEAM_ALREADY_REQUESTED -> {
                failure(source, "같은 팀에서 다른 플레이어가 먼저 5번 라인(미드)을 희망했습니다.");
                yield 0;
            }
            case NO_PENDING_START -> {
                failure(source, "팀 배정 후 게임 시작 카운트다운 중에 사용할 수 있습니다.");
                yield 0;
            }
            case NOT_PARTICIPANT -> {
                failure(source, "이번 게임의 참가자가 아닙니다.");
                yield 0;
            }
            case NO_MID_LANE -> {
                failure(source, "팀원이 5명이 아니기 때문에 5번 라인(미드)이 없습니다.");
                yield 0;
            }
        };
    }

    private static int unready(CommandSourceStack source, SemionGameManager gameManager) throws CommandSyntaxException {
        SemionGame game = activeWaitingGame(source, gameManager, "unready");
        if (game == null) {
            return 0;
        }

        ServerPlayer player = source.getPlayerOrException();
        if (!game.markNotReady(player.getUUID())) {
            failure(source, "준비 해제에 실패했습니다.");
            return 0;
        }

        success(source, "준비를 해제했습니다. 준비 인원=" + game.readyPlayerCount());
        return 1;
    }

    private static int spectate(CommandSourceStack source, SemionGameManager gameManager) throws CommandSyntaxException {
        SemionGame game = gameManager.activeGame().orElse(null);
        if (game == null || !game.rosterLocked() || game.phase() == RoundPhase.ENDED) {
            failure(source, "관전할 수 있는 진행 중인 게임이 없습니다.");
            return 0;
        }

        ServerPlayer player = source.getPlayerOrException();
        if (!game.addLateSpectator(source.getServer(), player)) {
            failure(source, "현재 상태에서는 관전으로 전환할 수 없습니다.");
            return 0;
        }

        success(source, "게임 관전으로 이동했습니다.");
        return 1;
    }

    private static int spectate(CommandSourceStack source, SemionGameManager gameManager, String teamName) throws CommandSyntaxException {
        SemionGame game = gameManager.activeGame().orElse(null);
        if (game == null || !game.rosterLocked() || game.phase() == RoundPhase.ENDED) {
            failure(source, "관전할 수 있는 진행 중인 게임이 없습니다.");
            return 0;
        }

        TeamId targetTeam;
        try {
            targetTeam = parseTeam(teamName);
        } catch (IllegalArgumentException exception) {
            failure(source, "알 수 없는 팀입니다. red, blue, green, yellow 중 하나를 사용하세요.");
            return 0;
        }

        if (!game.canSpectateTeam(targetTeam)) {
            failure(source, "현재 관전할 수 없는 팀입니다: " + targetTeam.name());
            return 0;
        }

        ServerPlayer player = source.getPlayerOrException();
        if (!game.addLateSpectator(source.getServer(), player, targetTeam)) {
            failure(source, "현재 상태에서는 관전으로 전환할 수 없습니다.");
            return 0;
        }

        success(source, targetTeam.name() + " 팀 관전으로 이동했습니다.");
        return 1;
    }

    private static int startSandbox(CommandSourceStack source, SemionGameManager gameManager) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        SemionGameManager.SandboxStartResult result = gameManager.startSandbox(source.getServer(), player);
        return switch (result) {
            case STARTED -> {
                success(source, "샌드박스 모드를 시작했습니다. 타워/인컴 명령은 샌드박스 세션에만 적용됩니다.");
                yield 1;
            }
            case REPLACED -> {
                success(source, "기존 샌드박스를 초기화하고 새 샌드박스를 시작했습니다.");
                yield 1;
            }
            case PLAYER_IN_MATCH -> {
                failure(source, "현재 경기 참가자 또는 시작 대기자로 등록되어 있어 샌드박스를 시작할 수 없습니다.");
                yield 0;
            }
            case FAILED -> {
                failure(source, "샌드박스 모드 시작에 실패했습니다.");
                yield 0;
            }
        };
    }

    private static int tutorial(
            CommandSourceStack source,
            SemionGameManager gameManager,
            boolean restart
    ) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        if (!restart && gameManager.showTutorial(source.getServer(), player.getUUID())) {
            return 1;
        }
        SemionGameManager.TutorialStartResult result = gameManager.startTutorial(source.getServer(), player);
        return switch (result) {
            case STARTED -> 1;
            case REPLACED -> {
                success(source, restart ? "튜토리얼을 처음부터 다시 시작했습니다." : "기존 연습장을 종료하고 튜토리얼을 시작했습니다.");
                yield 1;
            }
            case PLAYER_IN_MATCH -> {
                failure(source, "현재 경기 참가자 또는 시작 대기자는 튜토리얼에 들어갈 수 없습니다.");
                yield 0;
            }
            case FAILED -> {
                failure(source, "튜토리얼 시작에 실패했습니다.");
                yield 0;
            }
        };
    }

    private static int tutorialStatus(CommandSourceStack source, SemionGameManager gameManager) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        if (!gameManager.showTutorial(source.getServer(), player.getUUID())) {
            failure(source, "진행 중인 튜토리얼이 없습니다. /튜토리얼로 시작하세요.");
            return 0;
        }
        return 1;
    }

    private static int completeTutorial(CommandSourceStack source, SemionGameManager gameManager) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        if (!gameManager.completeTutorial(source.getServer(), player.getUUID())) {
            failure(source, "최종 방어선과 보스 설명까지 진행한 뒤 완료할 수 있습니다.");
            return 0;
        }
        return 1;
    }

    private static int leaveTutorial(CommandSourceStack source, SemionGameManager gameManager) throws CommandSyntaxException {
        if (!gameManager.leaveTutorial(source.getServer(), source.getPlayerOrException())) {
            failure(source, "진행 중인 튜토리얼이 없습니다.");
            return 0;
        }
        success(source, "튜토리얼을 종료하고 로비로 이동했습니다.");
        return 1;
    }

    private static int resetSandbox(CommandSourceStack source, SemionGameManager gameManager) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        SemionGameManager.SandboxStartResult result = gameManager.startSandbox(source.getServer(), player);
        if (result == SemionGameManager.SandboxStartResult.STARTED || result == SemionGameManager.SandboxStartResult.REPLACED) {
            success(source, "샌드박스를 초기화했습니다.");
            return 1;
        }
        if (result == SemionGameManager.SandboxStartResult.PLAYER_IN_MATCH) {
            failure(source, "현재 경기 참가자 또는 시작 대기자로 등록되어 있어 샌드박스를 초기화할 수 없습니다.");
            return 0;
        }
        failure(source, "샌드박스 초기화에 실패했습니다.");
        return 0;
    }

    private static int leaveSandbox(CommandSourceStack source, SemionGameManager gameManager) throws CommandSyntaxException {
        if (!gameManager.leaveSandbox(source.getServer(), source.getPlayerOrException())) {
            failure(source, "종료할 샌드박스 세션이 없습니다.");
            return 0;
        }
        success(source, "샌드박스에서 나왔습니다.");
        return 1;
    }

    private static int moveSandboxRound(
            CommandSourceStack source,
            SemionGameManager gameManager,
            int round
    ) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        if (!gameManager.moveSandboxToRound(source.getServer(), player.getUUID(), round)) {
            failure(source, "이동할 수 있는 본인 샌드박스가 없습니다.");
            return 0;
        }
        success(source, round + "라운드 준비 단계로 이동했습니다.");
        gameManager.sandboxGame(player.getUUID())
                .ifPresent(game -> gameManager.dialogService().showSandboxRoundControl(player, game));
        return 1;
    }

    private static int spectateSandbox(
            CommandSourceStack source,
            SemionGameManager gameManager,
            ServerPlayer owner
    ) throws CommandSyntaxException {
        ServerPlayer spectator = source.getPlayerOrException();
        SemionGameManager.SandboxSpectateResult result = gameManager.spectateSandbox(
                source.getServer(),
                spectator,
                owner.getUUID()
        );
        return switch (result) {
            case SUCCESS -> {
                success(source, owner.getGameProfile().name() + "님의 샌드박스 관전으로 이동했습니다.");
                yield 1;
            }
            case TARGET_NOT_IN_SANDBOX -> {
                failure(source, "대상 유저에게 진행 중인 샌드박스가 없습니다.");
                yield 0;
            }
            case CANNOT_SPECTATE_SELF -> {
                failure(source, "본인의 샌드박스는 관전할 수 없습니다.");
                yield 0;
            }
            case PLAYER_IN_MATCH -> {
                failure(source, "현재 경기 참가자 또는 시작 확정자는 샌드박스를 관전할 수 없습니다.");
                yield 0;
            }
            case FAILED -> {
                failure(source, "샌드박스 관전으로 이동하지 못했습니다.");
                yield 0;
            }
        };
    }

    private static LiteralArgumentBuilder<CommandSourceStack> sandboxCurrencyCommand(
            String name,
            SemionGameManager gameManager
    ) {
        return literal(name)
                .then(literal("diamond")
                        .then(argument("amount", IntegerArgumentType.integer(1))
                                .executes(context -> grantSandboxCurrency(
                                        context.getSource(),
                                        gameManager,
                                        SemionGameManager.SandboxCurrency.DIAMOND,
                                        IntegerArgumentType.getInteger(context, "amount")
                                ))))
                .then(literal("emerald")
                        .then(argument("amount", IntegerArgumentType.integer(1))
                                .executes(context -> grantSandboxCurrency(
                                        context.getSource(),
                                        gameManager,
                                        SemionGameManager.SandboxCurrency.EMERALD,
                                        IntegerArgumentType.getInteger(context, "amount")
                                ))))
                .then(literal("income")
                        .then(argument("amount", IntegerArgumentType.integer(1))
                                .executes(context -> grantSandboxCurrency(
                                        context.getSource(),
                                        gameManager,
                                        SemionGameManager.SandboxCurrency.INCOME,
                                        IntegerArgumentType.getInteger(context, "amount")
                                ))));
    }

    private static int grantSandboxCurrency(
            CommandSourceStack source,
            SemionGameManager gameManager,
            SemionGameManager.SandboxCurrency currency,
            int amount
    ) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        if (!gameManager.grantSandboxCurrency(player.getUUID(), currency, amount)) {
            failure(source, "진행 중인 샌드박스가 없습니다. /semiontd sandbox start를 먼저 사용하세요.");
            return 0;
        }
        success(source, "샌드박스 " + sandboxCurrencyLabel(currency) + " " + amount + "개를 지급했습니다.");
        return 1;
    }

    private static String sandboxCurrencyLabel(SemionGameManager.SandboxCurrency currency) {
        return switch (currency) {
            case DIAMOND -> "다이아";
            case EMERALD -> "에메랄드";
            case INCOME -> "수입";
        };
    }

    private static int setTestMode(CommandSourceStack source, SemionGameManager gameManager, boolean enabled) {
        SemionGame activeGame = gameManager.activeGame().orElse(null);
        if (activeGame != null && activeGame.rosterLocked()) {
            failure(source, "참가자 확정 후에는 테스트 모드를 변경할 수 없습니다.");
            return 0;
        }

        gameManager.setMatchMode(enabled ? MatchMode.TEST : MatchMode.NORMAL);
        success(source, "테스트 모드=" + enabled);
        return 1;
    }

    private static int status(CommandSourceStack source, SemionGameManager gameManager) {
        return sendStatusLines(source, statusLines(gameManager));
    }

    private static int statusTeams(CommandSourceStack source, SemionGameManager gameManager) {
        SemionGame game = gameManager.activeGame().orElse(null);
        if (game == null) {
            failure(source, "진행 중인 게임이 없습니다.");
            return 0;
        }
        return sendStatusLines(source, teamStatusLines(game));
    }

    private static int statusPlayers(CommandSourceStack source, SemionGameManager gameManager) {
        SemionGame game = gameManager.activeGame().orElse(null);
        if (game == null) {
            failure(source, "진행 중인 게임이 없습니다.");
            return 0;
        }
        return sendStatusLines(source, playerStatusLines(game));
    }

    private static int statusLanes(CommandSourceStack source, SemionGameManager gameManager) {
        SemionGame game = gameManager.activeGame().orElse(null);
        if (game == null) {
            failure(source, "진행 중인 게임이 없습니다.");
            return 0;
        }
        return sendStatusLines(source, laneStatusLines(game));
    }

    private static int sendStatusLines(CommandSourceStack source, List<String> lines) {
        for (String line : lines) {
            success(source, line);
        }
        return lines.isEmpty() ? 0 : 1;
    }

    public static List<String> statusLines(SemionGameManager gameManager) {
        List<String> lines = new ArrayList<>();
        SemionGame game = gameManager.activeGame().orElse(null);
        boolean lobbyLoaded = gameManager.lobbyWorld().isPresent();
        if (game == null) {
            lines.add("상태 activeGame=false, phase=NONE, matchMode="
                    + gameManager.matchMode()
                    + ", lobbyLoaded=" + lobbyLoaded
                    + ", arenaLoaded=false");
            gameManager.lastMatchResult().ifPresent(result -> lines.add("최근 결과 winners="
                    + winnersText(result)
                    + ", finalRound=" + result.finalRound()
                    + ", participants=" + result.participantCount()
                    + ", spectators=" + result.spectatorIds().size()));
            return lines;
        }

        lines.add("상태 activeGame=true, phase="
                + game.phase()
                + ", round=" + game.currentRound()
                + ", matchMode=" + gameManager.matchMode()
                + ", rosterLocked=" + game.rosterLocked());
        lines.add("운영 상태 ready="
                + game.readyPlayerCount()
                + ", activeParticipants=" + game.players().size()
                + ", spectators=" + game.spectatorCount()
                + ", lobbyLoaded=" + lobbyLoaded
                + ", arenaLoaded=" + loadedArenaCount(game) + "/" + TeamId.values().length);
        lines.addAll(teamStatusLines(game));
        return lines;
    }

    public static List<String> teamStatusLines(SemionGame game) {
        List<String> lines = new ArrayList<>();
        for (SemionTeam team : game.teams().values()) {
            lines.add("팀 " + team.id()
                    + " active=" + team.active()
                    + ", eliminated=" + team.eliminated()
                    + ", arenaLoaded=" + game.arena().teamArena(team.id()).isPresent()
                    + ", players=" + team.memberIds().size()
                    + ", lanes=" + team.laneGroup().lanes().size()
                    + ", boss=" + bossHealthStatus(team));
        }
        return lines;
    }

    public static List<String> laneStatusLines(SemionGame game) {
        List<String> lines = new ArrayList<>();
        for (SemionTeam team : game.teams().values()) {
            if (!team.active()) {
                continue;
            }
            for (PlayerLane lane : team.laneGroup().lanes()) {
                SemionPlayer owner = game.players().get(lane.ownerPlayer());
                BlockPos areaMin = lane.laneLayout().laneArea().min();
                BlockPos areaMax = lane.laneLayout().laneArea().max();
                BlockPos towerSample = centerBlockPos(areaMin, areaMax);
                lines.add("라인 " + team.id()
                        + "#" + lane.laneId()
                        + " player=" + (owner == null ? lane.ownerPlayer() : owner.name())
                        + ", towerSample=" + blockPosText(towerSample)
                        + ", laneArea=" + blockPosText(areaMin) + ".." + blockPosText(areaMax)
                        + ", monsters=" + lane.activeMonsters().size()
                        + ", towers=" + lane.towers().size());
            }
        }
        if (lines.isEmpty()) {
            lines.add("활성 라인 없음");
        }
        return lines;
    }

    public static List<String> playerStatusLines(SemionGame game) {
        List<String> lines = new ArrayList<>();
        if (game.players().isEmpty()) {
            lines.add("참가자 없음");
        } else {
            game.players().values().stream()
                    .sorted(java.util.Comparator.comparing(SemionPlayer::name))
                    .forEach(player -> lines.add("참가자 "
                            + player.name()
                            + " uuid=" + player.uuid()
                            + ", team=" + player.teamId()
                            + ", lane=" + player.laneId()
                            + ", eliminated=" + game.teams().get(player.teamId()).eliminated()));
        }

        List<UUID> spectators = game.matchSpectatorIds().stream()
                .filter(spectatorId -> !game.players().containsKey(spectatorId))
                .sorted()
                .toList();
        if (spectators.isEmpty()) {
            lines.add("관전자 없음");
        } else {
            spectators.forEach(spectatorId -> lines.add("관전자 uuid=" + spectatorId));
        }
        return lines;
    }

    private static int loadedArenaCount(SemionGame game) {
        int loaded = 0;
        for (TeamId teamId : TeamId.values()) {
            if (game.arena().teamArena(teamId).isPresent()) {
                loaded++;
            }
        }
        return loaded;
    }

    private static String bossHealthStatus(SemionTeam team) {
        if (team.eliminated()) {
            return "ELIMINATED";
        }
        return Math.round(team.laneGroup().boss().health())
                + "/"
                + Math.round(team.laneGroup().boss().maxHealth());
    }

    private static String blockPosText(BlockPos blockPos) {
        return blockPos.getX() + "," + blockPos.getY() + "," + blockPos.getZ();
    }

    private static BlockPos centerBlockPos(BlockPos min, BlockPos max) {
        return new BlockPos(
                Math.floorDiv(min.getX() + max.getX(), 2),
                Math.floorDiv(min.getY() + max.getY(), 2),
                Math.floorDiv(min.getZ() + max.getZ(), 2)
        );
    }

    private static String winnersText(MatchResult result) {
        if (result.winningTeams().isEmpty()) {
            return "none";
        }
        return result.winningTeams().stream()
                .map(Enum::name)
                .sorted()
                .collect(java.util.stream.Collectors.joining(","));
    }

    private static int statusDialog(CommandSourceStack source, SemionGameManager gameManager) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        SemionGame game = gameManager.playableGame(player.getUUID()).or(() -> gameManager.activeGame()).orElse(null);
        if (game != null) {
            gameManager.dialogService().showGameStatus(player, game);
            success(source, "상태 창을 열었습니다.");
            return 1;
        }

        Optional<MatchResult> lastResult = gameManager.lastMatchResult();
        if (lastResult.isPresent()) {
            gameManager.dialogService().showLastResult(player, lastResult.get());
            success(source, "최근 결과 창을 열었습니다.");
            return 1;
        }

        failure(source, "진행 중인 게임이나 최근 결과가 없습니다.");
        return 0;
    }

    private static int economy(CommandSourceStack source, SemionGameManager gameManager) throws CommandSyntaxException {
        SemionGame game = playableGame(source, gameManager);
        if (game == null) {
            failure(source, "진행 중인 게임 또는 샌드박스가 없습니다. /semiontd sandbox start를 사용하세요.");
            return 0;
        }

        SemionPlayer player = game.players().get(source.getPlayerOrException().getUUID());
        if (player == null) {
            failure(source, "현재 게임 참가자가 아닙니다.");
            return 0;
        }

        PlayerEconomy economy = player.economy();
        long nextGasUpgradeCost = nextGasUpgradeCost(game, economy);
        success(source, "경제 다이아=" + economy.diamond()
                + ", 에메랄드=" + economy.emerald()
                + ", 수입=" + economy.income()
                + ", 에메랄드/초=" + economy.emeraldPerSec()
                + ", 생산업글=" + economy.emeraldProductionUpgradeCount()
                + ", 다음업글비용=" + (nextGasUpgradeCost >= 0 ? nextGasUpgradeCost : "최대"));
        return 1;
    }

    private static int requestTeamMoney(
            CommandSourceStack source,
            SemionGameManager gameManager,
            int amount
    ) throws CommandSyntaxException {
        ServerPlayer requesterPlayer = source.getPlayerOrException();
        SemionGame game = gameManager.playableGame(requesterPlayer.getUUID()).orElse(null);
        if (game == null) {
            failure(source, "진행 중인 게임 또는 샌드박스가 없습니다. /semiontd sandbox start를 사용하세요.");
            return 0;
        }

        TeamMoneyTransferResult result = game.requestTeamMoney(requesterPlayer.getUUID(), amount);
        if (result.type() != TeamMoneyTransferResultType.SUCCESS) {
            failure(source, teamMoneyFailureMessage(result));
            return 0;
        }

        String requestId = result.requestId().orElseThrow();
        SemionPlayer requester = game.players().get(requesterPlayer.getUUID());
        notifyTeamMoneyRequest(source, game, requester, requestId, result.amount());
        success(source, teamMoneyRequestSuccessMessage(result.amount()));
        return 1;
    }

    static String teamMoneyRequestSuccessMessage(long amount) {
        return "다이아 " + amount + "개 지원 요청을 보냈습니다.";
    }

    private static int acceptTeamMoney(
            CommandSourceStack source,
            SemionGameManager gameManager,
            String requestId
    ) throws CommandSyntaxException {
        ServerPlayer senderPlayer = source.getPlayerOrException();
        SemionGame game = gameManager.playableGame(senderPlayer.getUUID()).orElse(null);
        if (game == null) {
            failure(source, "진행 중인 게임 또는 샌드박스가 없습니다. /semiontd sandbox start를 사용하세요.");
            return 0;
        }

        TeamMoneyTransferResult result = game.acceptTeamMoneyRequest(senderPlayer.getUUID(), requestId);
        if (result.type() != TeamMoneyTransferResultType.SUCCESS) {
            failure(source, teamMoneyFailureMessage(result));
            return 0;
        }

        result.requesterId()
                .flatMap(requesterId -> Optional.ofNullable(source.getServer().getPlayerList().getPlayer(requesterId)))
                .ifPresent(requester -> requester.sendSystemMessage(SemionText.prefixed(Component.literal(
                        senderPlayer.getGameProfile().name() + "님에게 다이아 " + result.amount() + "개를 받았습니다."
                ).withStyle(ChatFormatting.GREEN))));
        success(source, "다이아 " + result.amount() + "개를 보냈습니다.");
        return 1;
    }

    private static int notifyTeamMoneyRequest(
            CommandSourceStack source,
            SemionGame game,
            SemionPlayer requester,
            String requestId,
            long amount
    ) {
        if (requester == null) {
            return 0;
        }
        int notified = 0;
        String acceptCommand = "/semiontd money accept " + requestId;
        Component message = SemionText.prefixed(Component.empty()
                .append(Component.literal(requester.name() + "님이 다이아 " + amount + "개 지원을 요청했습니다. ")
                        .withStyle(ChatFormatting.YELLOW))
                .append(Component.literal("[보내기]")
                        .withStyle(style -> style
                                .withColor(ChatFormatting.GREEN)
                                .withClickEvent(new ClickEvent.RunCommand(acceptCommand))))
                .append(Component.literal(" 클릭 시 즉시 송금됩니다.").withStyle(ChatFormatting.GRAY)));

        for (SemionPlayer candidate : game.players().values()) {
            if (candidate.uuid().equals(requester.uuid()) || candidate.teamId() != requester.teamId()
                    || !EconomyService.canTransferDiamond(candidate)) {
                continue;
            }
            ServerPlayer onlinePlayer = source.getServer().getPlayerList().getPlayer(candidate.uuid());
            if (onlinePlayer == null) {
                continue;
            }
            onlinePlayer.sendSystemMessage(message);
            notified++;
        }
        return notified;
    }

    static String teamMoneyFailureMessage(TeamMoneyTransferResult result) {
        return switch (result.type()) {
            case DISABLED -> "팀원 간 다이아 지원 요청 기능이 비활성화되어 있습니다.";
            case INVALID_AMOUNT -> "요청 금액은 1 이상이어야 합니다.";
            case PLAYER_NOT_IN_GAME -> "현재 게임 참가자가 아닙니다.";
            case TEAM_NOT_ACTIVE -> "활성 팀 참가자만 다이아 지원을 요청하거나 보낼 수 있습니다.";
            case BUILDER_RESTRICTED -> "해적 빌더는 팀원 간 다이아 지원을 요청하거나 보내거나 받을 수 없습니다.";
            case NOT_TEAMMATE -> "같은 팀원의 요청에만 보낼 수 있습니다.";
            case SELF_TRANSFER -> "자기 자신의 요청에는 보낼 수 없습니다.";
            case RECEIVE_COOLDOWN_ACTIVE -> "아직 다이아를 받을 수 없습니다. 남은 라운드="
                    + result.remainingCooldownRounds();
            case AMOUNT_EXCEEDS_ROUND_LIMIT -> "요청 금액이 현재 라운드 한도를 초과했습니다. 최대="
                    + result.maxAllowedAmount();
            case REQUEST_NOT_FOUND -> "지원 요청을 찾을 수 없습니다. 이미 처리되었거나 만료된 요청입니다.";
            case REQUEST_ALREADY_OPEN -> "이미 처리 대기 중인 지원 요청이 있습니다. 팀원이 [보내기]를 누르거나 다음 라운드에 다시 요청해주세요.";
            case REQUEST_EXPIRED -> "지원 요청이 만료되었습니다. 같은 라운드 안에서만 보낼 수 있습니다.";
            case REQUESTER_NO_LONGER_ELIGIBLE -> "요청자가 더 이상 받을 수 없는 상태입니다.";
            case MATCH_ENDED -> "경기가 종료되어 다이아 지원을 요청하거나 보낼 수 없습니다.";
            case NOT_ENOUGH_DIAMOND -> "보낼 다이아가 부족합니다.";
            case SUCCESS -> "성공";
        };
    }

    private enum CurrencyDebugType {
        DIAMOND,
        EMERALD
    }

    private static int debugGiveCurrency(
            CommandSourceStack source,
            SemionGameManager gameManager,
            CurrencyDebugType currency,
            int amount,
            ServerPlayer targetPlayer
    ) throws CommandSyntaxException {
        ServerPlayer target = targetPlayer == null ? source.getPlayerOrException() : targetPlayer;
        SemionGame game = gameManager.playableGame(target.getUUID()).orElse(null);
        if (game == null) {
            failure(source, "대상 플레이어의 진행 중인 게임 또는 샌드박스가 없습니다: " + target.getGameProfile().name());
            return 0;
        }
        SemionPlayer semionPlayer = game.players().get(target.getUUID());
        if (semionPlayer == null) {
            failure(source, "현재 게임 참가자가 아닙니다: " + target.getGameProfile().name());
            return 0;
        }

        PlayerEconomy economy = semionPlayer.economy();
        if (currency == CurrencyDebugType.DIAMOND) {
            economy.addDiamond(amount);
        } else {
            economy.addEmerald(amount);
        }

        success(source, target.getGameProfile().name()
                + "에게 "
                + (currency == CurrencyDebugType.DIAMOND ? "다이아" : "에메랄드")
                + " "
                + amount
                + "개를 지급했습니다. 현재 다이아="
                + economy.diamond()
                + ", 에메랄드="
                + economy.emerald());
        return 1;
    }

    private static int profile(CommandSourceStack source, SemionGameManager gameManager) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        var profile = gameManager.profile(source.getServer(), player.getUUID(), player.getGameProfile().name());
        success(source, "프로필 장식재화=" + profile.cosmeticCurrency()
                + ", 플레이=" + profile.gamesPlayed()
                + ", 승=" + profile.wins()
                + ", 패=" + profile.losses()
                + ", 저장 직업=" + profile.selectedJobResource()
                        .flatMap(JobRegistry::find)
                        .map(job -> job.displayName().getString())
                        .orElse(JobRegistry.defaultJob().displayName().getString()));
        return 1;
    }

    private static int rating(CommandSourceStack source, SemionGameManager gameManager) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        Optional<PlayerRatingProfile> profile = gameManager.ratingProfile(player.getUUID());
        if (profile.isEmpty()) {
            success(source, "아직 Rating 기록이 없습니다. 첫 경기를 완료하면 1500 ELO에서 시작합니다.");
            return 1;
        }
        success(source, formatRatingProfile(profile.get()));
        return 1;
    }

    private static int ratingTop(CommandSourceStack source, SemionGameManager gameManager) {
        List<PlayerRatingProfile> profiles = gameManager.topRatingProfiles();
        if (profiles.isEmpty()) {
            success(source, "Rating Top: 아직 기록된 플레이어가 없습니다.");
            return 1;
        }
        success(source, "Rating Top " + profiles.size());
        int rank = 1;
        for (PlayerRatingProfile profile : profiles) {
            success(source, rank + ". " + profile.lastKnownName()
                    + " — " + profile.displayElo()
                    + " ELO (" + profile.wins() + "W " + profile.losses() + "L)");
            rank++;
        }
        return profiles.size();
    }

    private static int ratingSoftReset(CommandSourceStack source, SemionGameManager gameManager) {
        String confirmationKey = ratingSoftResetConfirmationKey(source);
        long now = System.currentTimeMillis();
        long confirmedUntil = RATING_SOFT_RESET_CONFIRMATIONS.getOrDefault(confirmationKey, 0L);
        if (confirmedUntil < now) {
            RATING_SOFT_RESET_CONFIRMATIONS.put(confirmationKey, now + RATING_SOFT_RESET_CONFIRMATION_MILLIS);
            success(source, "ELO 소프트 리셋 확인 필요: 30초 안에 /semiontd rating softreset 을 한 번 더 입력하면 백업 후 리셋됩니다.");
            return 1;
        }

        RATING_SOFT_RESET_CONFIRMATIONS.remove(confirmationKey);
        gameManager.softResetRatingsWithBackup(source.getServer()).whenComplete((result, error) -> {
            if (error != null) {
                failure(source, "ELO 소프트 리셋 실패: " + error.getMessage());
            } else {
                success(source, "ELO 소프트 리셋 완료. 백업: " + result.backupPath());
            }
        });
        return 1;
    }

    private static String ratingSoftResetConfirmationKey(CommandSourceStack source) {
        if (source.getEntity() instanceof ServerPlayer player) {
            return player.getUUID().toString();
        }
        return "console";
    }

    private static String formatRatingProfile(PlayerRatingProfile profile) {
        return "Rating: " + profile.displayElo()
                + " ELO, 전적=" + profile.gamesPlayed()
                + "전 " + profile.wins()
                + "승 " + profile.losses()
                + "패, 시스템=" + profile.ratingSystemId()
                + " v" + profile.ratingVersion();
    }

    private static int listJobs(CommandSourceStack source) {
        success(source, "기본값:");
        printJob(source, JobRegistry.defaultJob());
        for (JobRegistry.Category category : JobRegistry.Category.values()) {
            List<SemionJob> jobs = category.builders();
            success(source, jobListCategoryLabel(category.label(), jobs) + ":");
            jobs.forEach(job -> printJob(source, job));
        }
        return JobRegistry.all().size();
    }

    private static void printJob(CommandSourceStack source, SemionJob job) {
        String state = JobRegistry.isEnabled(job) ? "활성" : "비활성";
        success(source, " - [" + state + "] " + job.id() + " => " + job.displayName().getString());
        for (Component line : job.description()) {
            success(source, "   " + line.getString());
        }
    }

    private static String jobListCategoryLabel(String category, List<SemionJob> jobs) {
        long enabled = jobs.stream().filter(JobRegistry::isEnabled).count();
        return category + " (활성 " + enabled + "/" + jobs.size() + ")";
    }

    private static int currentJob(CommandSourceStack source, SemionGameManager gameManager) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        SemionGame game = gameManager.activeGame().orElse(null);
        if (game == null) {
            failure(source, "열린 로비가 없습니다. 관리자에게 /semiontd create 실행을 요청하세요.");
            return 0;
        }

        SemionPlayer semionPlayer = game.players().get(player.getUUID());
        SemionJob job = semionPlayer != null
                ? semionPlayer.job().orElse(JobRegistry.defaultJob())
                : game.selectedJobOrDefault(player.getUUID());
        success(source, "현재 직업: "
                + job.id()
                + " => "
                + job.displayName().getString());
        return 1;
    }

    private static int jobDialog(CommandSourceStack source, SemionGameManager gameManager) throws CommandSyntaxException {
        return jobDialog(source, gameManager, null);
    }

    private static int jobDialog(
            CommandSourceStack source,
            SemionGameManager gameManager,
            JobRegistry.Category group
    ) throws CommandSyntaxException {
        SemionGame game = gameManager.activeGame().orElse(null);
        if (game == null) {
            failure(source, "열린 로비가 없습니다. 관리자에게 /semiontd create 실행을 요청하세요.");
            return 0;
        }
        ServerPlayer player = source.getPlayerOrException();
        if (group == null) {
            gameManager.dialogService().showJobSelection(player, game);
        } else {
            gameManager.dialogService().showJobSelection(player, game, group);
        }
        success(source, "직업 선택 창을 열었습니다.");
        return 1;
    }

    private static int manageJobs(
            CommandSourceStack source,
            SemionGameManager gameManager,
            JobRegistry.Category group
    ) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        if (group == null) {
            gameManager.dialogService().showJobManagement(player);
        } else {
            gameManager.dialogService().showJobManagement(player, group);
        }
        return 1;
    }

    private static int setJobEnabled(
            CommandSourceStack source,
            SemionGameManager gameManager,
            String rawJobId,
            boolean enabled
    ) {
        Identifier jobId;
        try {
            jobId = parseJobId(rawJobId);
        } catch (IllegalArgumentException exception) {
            failure(source, exception.getMessage());
            return 0;
        }
        Optional<SemionJob> job = JobRegistry.find(jobId);
        if (job.isEmpty()) {
            failure(source, "알 수 없는 직업입니다: " + jobId + ". /semiontd job list를 확인하세요.");
            return 0;
        }
        if (job.get() == JobRegistry.defaultJob()) {
            failure(source, "무직은 안전한 기본값이므로 킬스위치 대상이 아닙니다.");
            return 0;
        }
        gameManager.setJobEnabled(source.getServer(), jobId, enabled).whenComplete((saved, error) -> {
            if (error != null || !saved) {
                failure(source, "다른 설정 작업이 진행 중이거나 jobs.json에 저장하지 못해 변경을 취소했습니다.");
                return;
            }
            Component announcement = jobAvailabilityAnnouncement(job.get(), enabled);
            source.getServer().getPlayerList().broadcastSystemMessage(announcement, false);
            if (source.getEntity() instanceof ServerPlayer player) {
                if (!player.isRemoved()) {
                    gameManager.dialogService().showJobManagement(player, JobRegistry.categoryOf(job.get()));
                }
            } else {
                source.sendSuccess(() -> announcement, false);
            }
        });
        return 1;
    }

    static Component jobAvailabilityAnnouncement(SemionJob job, boolean enabled) {
        return SemionText.prefixedError(
                job.displayName().getString() + " 직업이 " + (enabled ? "활성화" : "비활성화") + "되었습니다."
        );
    }

    private static int jobStatisticsDialog(
            CommandSourceStack source,
            SemionGameManager gameManager
    ) throws CommandSyntaxException {
        gameManager.dialogService().showJobStatistics(
                source.getPlayerOrException(),
                gameManager.jobStatisticsSnapshot(),
                gameManager.jobStatisticsState()
        );
        return 1;
    }

    private static int jobStatisticsDialog(
            CommandSourceStack source,
            SemionGameManager gameManager,
            JobRegistry.Category group
    ) throws CommandSyntaxException {
        gameManager.dialogService().showJobStatistics(
                source.getPlayerOrException(),
                gameManager.jobStatisticsSnapshot(),
                gameManager.jobStatisticsState(),
                group
        );
        return 1;
    }

    private static int jobStatisticsDetailDialog(
            CommandSourceStack source,
            SemionGameManager gameManager,
            String rawJobId
    ) throws CommandSyntaxException {
        Identifier jobId = Identifier.tryParse(rawJobId);
        if (jobId == null) {
            failure(source, "올바르지 않은 직업 ID입니다: " + rawJobId);
            return 0;
        }
        gameManager.dialogService().showJobStatisticsDetail(
                source.getPlayerOrException(),
                gameManager.jobStatisticsSnapshot(),
                gameManager.jobStatisticsState(),
                jobId.toString()
        );
        return 1;
    }

    private static int traitDialog(CommandSourceStack source, SemionGameManager gameManager) throws CommandSyntaxException {
        if (!ensureTraitsEnabled(source, gameManager)) {
            return 0;
        }
        ServerPlayer player = source.getPlayerOrException();
        SemionGame game = gameManager.activeGame().orElse(null);
        boolean sandbox = gameManager.sandboxGame(player.getUUID()).isPresent();
        if (game == null && !sandbox) {
            failure(source, "참여 중인 로비 또는 샌드박스가 없습니다.");
            return 0;
        }
        SemionPlayer semionPlayer = game == null ? null : game.players().get(player.getUUID());
        if (!sandbox && game.phase() != RoundPhase.WAITING && semionPlayer != null) {
            gameManager.dialogService().showAppliedTraits(player, semionPlayer.traitLoadout());
            success(source, "현재 적용 중인 특성을 열었습니다.");
            return 1;
        }
        gameManager.dialogService().showTraitSelection(
                player,
                gameManager.traitLoadoutOrDefault(player.getUUID()),
                sandbox ? -1 : Math.max(0, gameManager.traitSelectionSecondsRemaining(player.getUUID()))
        );
        success(source, "특성 선택 창을 열었습니다.");
        return 1;
    }

    private static int traitDialog(CommandSourceStack source, SemionGameManager gameManager, String rawSlot) throws CommandSyntaxException {
        if (!ensureTraitsEnabled(source, gameManager)) {
            return 0;
        }
        ServerPlayer player = source.getPlayerOrException();
        SemionGame game = gameManager.activeGame().orElse(null);
        boolean sandbox = gameManager.sandboxGame(player.getUUID()).isPresent();
        if (game == null && !sandbox) {
            failure(source, "참여 중인 로비 또는 샌드박스가 없습니다.");
            return 0;
        }
        TraitSlot slot;
        try {
            slot = parseTraitSlot(rawSlot);
        } catch (IllegalArgumentException exception) {
            failure(source, exception.getMessage());
            return 0;
        }
        gameManager.dialogService().showTraitSelection(
                player,
                gameManager.traitLoadoutOrDefault(player.getUUID()),
                sandbox ? -1 : Math.max(0, gameManager.traitSelectionSecondsRemaining(player.getUUID())),
                slot
        );
        success(source, slot.displayName() + " 선택 창을 열었습니다.");
        return 1;
    }

    private static int currentTrait(CommandSourceStack source, SemionGameManager gameManager) throws CommandSyntaxException {
        if (!ensureTraitsEnabled(source, gameManager)) {
            return 0;
        }
        ServerPlayer player = source.getPlayerOrException();
        if (gameManager.activeGame().isEmpty() && gameManager.sandboxGame(player.getUUID()).isEmpty()) {
            failure(source, "참여 중인 로비 또는 샌드박스가 없습니다.");
            return 0;
        }
        TraitLoadout loadout = gameManager.traitLoadoutOrDefault(player.getUUID());
        success(source, "현재 특성: 주특성="
                + traitName(loadout.primaryTraitId())
                + ", 부특성="
                + traitName(loadout.secondaryTraitId()));
        return 1;
    }

    private static int listTraits(CommandSourceStack source, SemionGameManager gameManager) {
        if (!ensureTraitsEnabled(source, gameManager)) {
            return 0;
        }
        List<String> lines = new ArrayList<>();
        for (SemionTrait trait : TraitRegistry.all()) {
            lines.add(trait.id() + " => " + trait.displayName().getString());
        }
        source.sendSuccess(() -> SemionText.prefixedPlain(String.join("\n", lines)), false);
        return lines.isEmpty() ? 0 : 1;
    }

    private static int selectTrait(CommandSourceStack source, SemionGameManager gameManager, String rawSlot, String rawTraitId)
            throws CommandSyntaxException {
        if (!ensureTraitsEnabled(source, gameManager)) {
            return 0;
        }
        ServerPlayer player = source.getPlayerOrException();
        SemionGame game = gameManager.activeGame().orElse(null);
        boolean sandbox = gameManager.sandboxGame(player.getUUID()).isPresent();
        if (game == null && !sandbox) {
            failure(source, "참여 중인 로비 또는 샌드박스가 없습니다.");
            return 0;
        }
        TraitSlot slot;
        try {
            slot = parseTraitSlot(rawSlot);
        } catch (IllegalArgumentException exception) {
            failure(source, exception.getMessage());
            return 0;
        }
        Identifier traitId;
        try {
            traitId = parseTraitId(rawTraitId);
        } catch (IllegalArgumentException exception) {
            failure(source, exception.getMessage());
            return 0;
        }
        TraitSelectionSession.SelectionResult result = gameManager.selectTrait(
                source.getServer(),
                player.getUUID(),
                slot,
                traitId
        );
        if (result != TraitSelectionSession.SelectionResult.SELECTED) {
            failure(source, traitSelectionFailureMessage(result, traitId));
            return 0;
        }
        TraitLoadout loadout = gameManager.traitLoadoutOrDefault(player.getUUID());
        success(source, slot.displayName()
                + "을 선택했습니다: "
                + traitName(loadout.traitId(slot))
                + " (주특성 100%, 부특성 50%)");
        SemionPlayer joinedPlayer = game == null ? null : game.players().get(player.getUUID());
        if (!sandbox && joinedPlayer != null) {
            gameManager.dialogService().showAppliedTraits(player, joinedPlayer.traitLoadout());
            return 1;
        }
        gameManager.dialogService().showTraitSelection(
                player,
                loadout,
                sandbox ? -1 : Math.max(0, gameManager.traitSelectionSecondsRemaining(player.getUUID()))
        );
        return 1;
    }

    private static int selectJob(CommandSourceStack source, SemionGameManager gameManager, String rawJobId)
            throws CommandSyntaxException {
        SemionGame game = gameManager.activeGame().orElse(null);
        if (game == null) {
            failure(source, "열린 로비가 없습니다. 먼저 /semiontd create를 실행하세요.");
            return 0;
        }
        if (gameManager.startCountdownActive()) {
            failure(source, "시작 카운트다운이 이미 진행 중입니다.");
            return 0;
        }

        Identifier jobId;
        try {
            jobId = parseJobId(rawJobId);
        } catch (IllegalArgumentException exception) {
            failure(source, exception.getMessage());
            return 0;
        }

        Optional<SemionJob> selectedJob = JobRegistry.find(jobId);
        if (selectedJob.isEmpty()) {
            failure(source, "알 수 없는 직업입니다: " + jobId + ". /semiontd job list를 확인하세요.");
            return 0;
        }
        if (!JobRegistry.isEnabled(selectedJob.get())) {
            failure(source, "관리자에 의해 비활성화된 직업입니다: " + selectedJob.get().displayName().getString());
            return 0;
        }

        ServerPlayer player = source.getPlayerOrException();
        UUID playerId = player.getUUID();
        SemionJob job;
        if (game.canConfigureRoster()) {
            if (!game.selectJob(playerId, jobId)) {
                failure(source, "알 수 없는 직업입니다: " + jobId + ". /semiontd job list를 확인하세요.");
                return 0;
            }
            job = game.selectedJobOrDefault(playerId);
        } else {
            if (game.phase() != RoundPhase.ENDED && game.isActiveParticipant(playerId)) {
                failure(source, "진행 중인 경기 참가자는 직업을 변경할 수 없습니다. 다음 경기에 적용하려면 경기 종료 후 다시 선택하세요.");
                return 0;
            }
            job = selectedJob.get();
        }

        gameManager.saveSelectedJob(source.getServer(), playerId, player.getGameProfile().name(), job.id());
        success(source, "직업을 선택했습니다: "
                + job.id()
                + " => "
                + job.displayName().getString()
                + " (다음 로비부터 자동 적용)");
        return 1;
    }

    private static int emeraldUp(CommandSourceStack source, SemionGameManager gameManager) throws CommandSyntaxException {
        SemionGame game = playableGame(source, gameManager);
        if (game == null) {
            failure(source, "진행 중인 게임 또는 샌드박스가 없습니다. /semiontd sandbox start를 사용하세요.");
            return 0;
        }

        UUID playerId = source.getPlayerOrException().getUUID();
        boolean upgraded = game.upgradeGasProduction(playerId);
        if (!upgraded) {
            failure(source, "에메랄드 생산 업그레이드에 실패했습니다.");
            return 0;
        }

        PlayerEconomy economy = game.players().get(playerId).economy();
        long nextGasUpgradeCost = nextGasUpgradeCost(game, economy);
        success(source, "에메랄드 생산을 업그레이드했습니다. 에메랄드/초=" + economy.emeraldPerSec()
                + ", 생산업글=" + economy.emeraldProductionUpgradeCount()
                + ", 다음비용=" + (nextGasUpgradeCost >= 0 ? nextGasUpgradeCost : "최대"));
        return 1;
    }

    private static int towerLimitUp(CommandSourceStack source, SemionGameManager gameManager) throws CommandSyntaxException {
        SemionGame game = playableGame(source, gameManager);
        if (game == null) {
            failure(source, "진행 중인 게임 또는 샌드박스가 없습니다. /semiontd sandbox start를 사용하세요.");
            return 0;
        }

        UUID playerId = source.getPlayerOrException().getUUID();
        boolean upgraded = game.purchaseTowerLimit(playerId);
        if (!upgraded) {
            failure(source, "타워 설치 수 증가 구매에 실패했습니다.");
            return 0;
        }

        PlayerEconomy economy = game.players().get(playerId).economy();
        long nextDiamondCost = game.nextTowerLimitPurchaseDiamondCost(playerId);
        long nextEmeraldCost = game.nextTowerLimitPurchaseEmeraldCost(playerId);
        success(source, "타워 설치 수를 증가시켰습니다. 현재제한=" + game.towerLimitForPlayer(playerId)
                + ", 구매횟수=" + economy.towerLimitPurchaseCount()
                + ", 다음비용=" + formatTowerLimitPurchaseCost(nextDiamondCost, nextEmeraldCost));
        return 1;
    }

    private static int placeTestTower(CommandSourceStack source, SemionGameManager gameManager)
            throws CommandSyntaxException {
        SemionGame game = playableGame(source, gameManager);
        if (game == null) {
            failure(source, "진행 중인 게임 또는 샌드박스가 없습니다. /semiontd sandbox start를 사용하세요.");
            return 0;
        }

        ServerPlayer player = source.getPlayerOrException();
        TowerPlacementResult result = TestTowerService.placeTestTower(game, player.getUUID(), player.blockPosition());
        if (result != TowerPlacementResult.SUCCESS) {
            failure(source, "테스트 타워 설치 실패: " + placementFailureMessage(result));
            return 0;
        }

        success(source, towerPlacementSuccessMessage("테스트 타워"));
        return 1;
    }

    private static int listProductionTowers(CommandSourceStack source, SemionGameManager gameManager)
            throws CommandSyntaxException {
        SemionGame game = playableGame(source, gameManager);
        if (game == null) {
            failure(source, "진행 중인 게임 또는 샌드박스가 없습니다. /semiontd sandbox start를 사용하세요.");
            return 0;
        }

        ServerPlayer player = source.getPlayerOrException();
        List<ProductionTowerCatalog.CatalogEntry> entries = ProductionTowerService.availableTowers(game, player.getUUID());
        if (entries.isEmpty()) {
            failure(source, "사용할 수 있는 타워가 없습니다.");
            return 0;
        }

        success(source, "사용 가능한 타워:");
        for (ProductionTowerCatalog.CatalogEntry entry : entries) {
            success(source, " - " + entry.type().id()
                    + " => " + entry.type().displayName()
                    + " 다이아비용=" + entry.type().mineralCost());
        }
        return entries.size();
    }

    private static int buildProductionTower(CommandSourceStack source, SemionGameManager gameManager, String towerId)
            throws CommandSyntaxException {
        SemionGame game = playableGame(source, gameManager);
        if (game == null) {
            failure(source, "진행 중인 게임 또는 샌드박스가 없습니다. /semiontd sandbox start를 사용하세요.");
            return 0;
        }

        ServerPlayer player = source.getPlayerOrException();
        TowerPlacementResult result = ProductionTowerService.placeTower(game, player.getUUID(), player.blockPosition(), towerId);
        if (result != TowerPlacementResult.SUCCESS) {
            if (result == TowerPlacementResult.OUTSIDE_LANE_AREA
                    && ProductionTowerCatalog.find(towerId).map(entry -> kim.biryeong.semiontd.tower.augment.AugmentTowers.is(
                            entry.type(), kim.biryeong.semiontd.tower.augment.AugmentTowers.AMBUSH_WORKSHOP)).orElse(false)) {
                PlayerLane lane = game.playerLane(player.getUUID()).orElse(null);
                if (lane != null) {
                    failure(source, kim.biryeong.semiontd.tower.augment.AugmentTowerService.placementProblem(
                            lane, kim.biryeong.semiontd.tower.augment.AugmentTowers.AMBUSH_WORKSHOP));
                    return 0;
                }
            }
            failure(source, "타워 설치 실패: " + placementFailureMessage(result));
            return 0;
        }

        String towerName = ProductionTowerCatalog.find(towerId)
                .map(entry -> entry.type().displayName())
                .orElse(towerId);
        success(source, towerPlacementSuccessMessage(towerName));
        return 1;
    }

    private static int towerDialog(CommandSourceStack source, SemionGameManager gameManager)
            throws CommandSyntaxException {
        return towerDialog(source, gameManager, null);
    }

    /** 마왕의 [스킬 배정] 상자 창. 타워 관리 창의 버튼이 부릅니다. */
    private static int demonLordSkills(CommandSourceStack source, SemionGameManager gameManager)
            throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        SemionPlayer semionPlayer = demonLordParticipant(source, gameManager);
        if (semionPlayer == null) {
            return 0;
        }
        new DemonLordSkillGui(player, semionPlayer.economy()).open();
        return 1;
    }

    /** 마왕의 [스탯 배정] 상자 창. 예전에는 핫바 도구를 우클릭해 열었습니다. */
    private static int demonLordStats(CommandSourceStack source, SemionGameManager gameManager)
            throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        if (demonLordParticipant(source, gameManager) == null) {
            return 0;
        }
        new DemonLordStatGui(player).open();
        return 1;
    }

    /**
     * 마왕 인컴 자동 전송 설정. 인자가 없으면 설정 창을 엽니다.
     *
     * @param percent 막대에서 고른 0~100 값
     */
    private static int demonLordIncome(
            CommandSourceStack source,
            SemionGameManager gameManager,
            Boolean enabled,
            Double percent
    ) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        if (demonLordParticipant(source, gameManager) == null) {
            return 0;
        }
        DemonLordState state = DemonLordStates.getOrCreate(player.getUUID());
        if (enabled != null) {
            state.setAutoIncomeEnabled(enabled);
            success(source, enabled ? "인컴 자동 전송을 켰습니다." : "인컴 자동 전송을 껐습니다.");
        }
        if (percent != null) {
            state.setAutoIncomeThreshold(percent / 100.0);
            state.setAutoIncomeEnabled(true);
            success(source, "에메랄드가 한도의 " + Math.round(state.autoIncomeThreshold() * 100.0)
                    + "% 이상이면 인컴을 자동으로 보냅니다.");
        }
        SemionGame game = playableGame(source, gameManager);
        gameManager.dialogService().showDemonLordIncome(player, game);
        return 1;
    }

    /** 명령으로 만드는 설계도의 어그로(편집 창이 생기기 전 임시 기본값). */
    private static final int BLUEPRINT_DEFAULT_AGGRO = 25;

    /**
     * 명령으로 받은 설계 능력치. options는 '+'로 이은 항목들입니다(없으면 '-'): 대상 우선도(first, strongest, weakest,
     * nearest, sent), 피해 유형(physical, magic, true), 모듈은 id.단계(예: multishot.2).
     */
    private static kim.biryeong.semiontd.tower.blueprint.BlueprintStats blueprintStatsArgument(
            com.mojang.brigadier.context.CommandContext<CommandSourceStack> context, String options)
            throws CommandSyntaxException {
        var damageType = kim.biryeong.semiontd.entity.monster.DamageType.PHYSICAL;
        var priority = kim.biryeong.semiontd.tower.blueprint.BlueprintTargetPriority.FIRST;
        java.util.Map<kim.biryeong.semiontd.tower.blueprint.BlueprintModule, Integer> modules = new java.util.LinkedHashMap<>();
        for (String token : options == null || options.equals("-") ? new String[0] : options.split("\\+")) {
            String lower = token.trim().toLowerCase(java.util.Locale.ROOT);
            if (lower.isEmpty()) {
                continue;
            }
            var asPriority = kim.biryeong.semiontd.tower.blueprint.BlueprintTargetPriority.byId(lower);
            if (asPriority.isPresent()) {
                priority = asPriority.get();
                continue;
            }
            if (lower.equals("physical") || lower.equals("magic") || lower.equals("true")) {
                damageType = kim.biryeong.semiontd.entity.monster.DamageType.valueOf(lower.toUpperCase(java.util.Locale.ROOT));
                continue;
            }
            int dot = lower.lastIndexOf('.');
            var module = kim.biryeong.semiontd.tower.blueprint.BlueprintModule.byId(dot < 0 ? lower : lower.substring(0, dot));
            if (module.isEmpty()) {
                throw new com.mojang.brigadier.exceptions.SimpleCommandExceptionType(
                        net.minecraft.network.chat.Component.literal("모르는 항목입니다: " + token)).create();
            }
            int level = 1;
            if (dot >= 0) {
                try {
                    level = Integer.parseInt(lower.substring(dot + 1));
                } catch (NumberFormatException exception) {
                    throw new com.mojang.brigadier.exceptions.SimpleCommandExceptionType(
                            net.minecraft.network.chat.Component.literal("단계는 숫자여야 합니다: " + token)).create();
                }
            }
            modules.put(module.get(), level);
        }
        return new kim.biryeong.semiontd.tower.blueprint.BlueprintStats(
                DoubleArgumentType.getDouble(context, "health"),
                DoubleArgumentType.getDouble(context, "damage"),
                IntegerArgumentType.getInteger(context, "interval"),
                DoubleArgumentType.getDouble(context, "range"),
                BLUEPRINT_DEFAULT_AGGRO,
                damageType,
                modules,
                priority
        );
    }

    private static int blueprintLibraryGui(CommandSourceStack source, SemionGameManager gameManager)
            throws CommandSyntaxException {
        new kim.biryeong.semiontd.tower.blueprint.BlueprintLibraryGui(source.getPlayerOrException(), gameManager).open();
        return 1;
    }

    private static int blueprintEditorGui(CommandSourceStack source, SemionGameManager gameManager)
            throws CommandSyntaxException {
        new kim.biryeong.semiontd.tower.blueprint.BlueprintEditorGui(source.getPlayerOrException(), gameManager).open();
        return 1;
    }

    private static int blueprintCreate(
            CommandSourceStack source,
            SemionGameManager gameManager,
            kim.biryeong.semiontd.tower.blueprint.BlueprintStats stats,
            String visual,
            String name
    ) throws CommandSyntaxException {
        var result = kim.biryeong.semiontd.tower.blueprint.BlueprintService.save(source.getPlayerOrException(), gameManager,
                kim.biryeong.semiontd.tower.blueprint.BlueprintDesign.of(name, stats, visual));
        result.thenAccept(outcome -> outcome.messages().forEach(message -> {
            if (outcome.success()) {
                success(source, message);
            } else {
                failure(source, message);
            }
        }));
        return 1;
    }

    private static int blueprintDelete(CommandSourceStack source, SemionGameManager gameManager, int number)
            throws CommandSyntaxException {
        var result = kim.biryeong.semiontd.tower.blueprint.BlueprintService.delete(source.getPlayerOrException(), gameManager, number - 1);
        result.thenAccept(outcome -> outcome.messages().forEach(message -> {
            if (outcome.success()) {
                success(source, message);
            } else {
                failure(source, message);
            }
        }));
        return 1;
    }

    private static int blueprintPrice(CommandSourceStack source, kim.biryeong.semiontd.tower.blueprint.BlueprintStats stats) {
        var invalid = kim.biryeong.semiontd.tower.blueprint.BlueprintPricing.validate(stats);
        if (invalid.isPresent()) {
            failure(source, invalid.get());
            return 0;
        }
        long price = kim.biryeong.semiontd.tower.blueprint.BlueprintPricing.price(stats);
        success(source, String.format(java.util.Locale.ROOT, "가격 %d, 타워 수 %d (초당 피해 %.1f, 위력 %.2f)",
                price,
                kim.biryeong.semiontd.tower.blueprint.BlueprintPricing.slotCost(price),
                stats.damagePerSecond(),
                kim.biryeong.semiontd.tower.blueprint.BlueprintPricing.power(stats)));
        return 1;
    }

    private static int blueprintList(CommandSourceStack source, SemionGameManager gameManager) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        kim.biryeong.semiontd.tower.blueprint.BlueprintService.ensureLoaded(player, gameManager);
        var designs = kim.biryeong.semiontd.tower.blueprint.BlueprintLibrary.designs(player.getUUID());
        if (designs.isEmpty()) {
            success(source, "저장한 설계도가 없습니다. /semiontd blueprint create 로 만드세요.");
            return 1;
        }
        int number = 1;
        for (var design : designs) {
            var stats = design.stats();
            var invalid = kim.biryeong.semiontd.tower.blueprint.BlueprintPricing.validate(stats);
            long price = kim.biryeong.semiontd.tower.blueprint.BlueprintPricing.price(stats);
            success(source, number++ + ". " + design.name() + " - 가격 " + price + ", 타워 수 "
                    + kim.biryeong.semiontd.tower.blueprint.BlueprintPricing.slotCost(price)
                    + invalid.map(reason -> " (지금은 못 씀: " + reason + ")").orElse(""));
        }
        return designs.size();
    }

    private static int blueprintVisuals(CommandSourceStack source, String filter) {
        String needle = filter == null ? "" : filter.strip();
        var options = kim.biryeong.semiontd.tower.blueprint.BlueprintVisuals.options().stream()
                .filter(option -> needle.isEmpty() || option.sourceName().contains(needle) || option.sourceTowerId().contains(needle))
                .toList();
        int shown = 0;
        for (var option : options) {
            if (shown++ >= 40) {
                success(source, "... 외 " + (options.size() - 40) + "개. 이름 일부로 좁혀 보세요.");
                break;
            }
            success(source, option.sourceName() + " - " + option.sourceTowerId());
        }
        if (options.isEmpty()) {
            failure(source, "맞는 겉모습이 없습니다.");
        }
        return options.size();
    }

    private static SemionPlayer demonLordParticipant(CommandSourceStack source, SemionGameManager gameManager)
            throws CommandSyntaxException {
        SemionGame game = playableGame(source, gameManager);
        if (game == null) {
            failure(source, "진행 중인 게임 또는 샌드박스가 없습니다.");
            return null;
        }
        SemionPlayer semionPlayer = game.players().get(source.getPlayerOrException().getUUID());
        if (!DemonLordIncome.isDemonLord(semionPlayer)) {
            failure(source, "마왕 빌더만 쓸 수 있습니다.");
            return null;
        }
        DemonLordStates.getOrCreate(semionPlayer.uuid());
        return semionPlayer;
    }

    private static int towerDialog(CommandSourceStack source, SemionGameManager gameManager, String group)
            throws CommandSyntaxException {
        SemionGame game = playableGame(source, gameManager);
        if (game == null) {
            failure(source, "진행 중인 게임 또는 샌드박스가 없습니다. /semiontd sandbox start를 사용하세요.");
            return 0;
        }
        gameManager.dialogService().showTowerControl(
                source.getPlayerOrException(),
                game,
                gameManager.buildGuideService(),
                group
        );
        success(source, group == null ? "타워 관리 창을 열었습니다." : group + " 계열 타워를 열었습니다.");
        return 1;
    }

    /**
     * Opens the 개발자 patch console for one tower.
     *
     * <p>Reached from a button on that tower's own details dialog, so the tower is identified by
     * the block the player already clicked. Listing the whole lane instead would be unreadable —
     * five towers all named 알파 tell the player nothing about which block on the lane they are.
     */
    private static int developerConsole(
            CommandSourceStack source,
            SemionGameManager gameManager,
            GridPosition position
    ) throws CommandSyntaxException {
        SemionGame game = playableGame(source, gameManager);
        ServerPlayer player = source.getPlayerOrException();
        if (game == null) {
            failure(source, "진행 중인 게임 또는 샌드박스가 없습니다.");
            return 0;
        }
        PlayerLane lane = game.playerLane(player.getUUID()).orElse(null);
        if (lane == null) {
            failure(source, "담당 라인을 찾을 수 없습니다.");
            return 0;
        }
        GridPosition target = position == null
                ? GridPosition.from(player.blockPosition())
                : position;
        Tower tower = lane.towerAt(target);
        if (!(tower instanceof DeveloperTower developerTower)
                || !DeveloperTowers.isGrowthTower(tower.type())
                || !player.getUUID().equals(tower.ownerPlayer())) {
            failure(source, "패치할 수 있는 개발자 타워가 아닙니다.");
            return 0;
        }
        new DeveloperPatchGui(player, game, developerTower).open();
        return 1;
    }

    private static int gardenerSkills(CommandSourceStack source, SemionGameManager gameManager)
            throws CommandSyntaxException {
        SemionGame game = playableGame(source, gameManager);
        ServerPlayer player = source.getPlayerOrException();
        if (game == null) {
            failure(source, "진행 중인 게임 또는 샌드박스가 없습니다.");
            return 0;
        }
        var gardener = game.playerLane(player.getUUID()).stream()
                .flatMap(lane -> lane.towers().stream())
                .filter(tower -> tower instanceof kim.biryeong.semiontd.tower.plant.GardenerTower
                        && player.getUUID().equals(tower.ownerPlayer()) && !tower.isTemporaryCopy())
                .map(kim.biryeong.semiontd.tower.plant.GardenerTower.class::cast)
                .findFirst();
        if (gardener.isEmpty()) {
            failure(source, "정원사를 설치해야 스킬을 강화할 수 있습니다.");
            return 0;
        }
        new kim.biryeong.semiontd.tower.plant.GardenerSkillGui(player, game, gardener.get()).open();
        return 1;
    }

    private static int heroShop(CommandSourceStack source, SemionGameManager gameManager)
            throws CommandSyntaxException {
        SemionGame game = playableGame(source, gameManager);
        ServerPlayer player = source.getPlayerOrException();
        if (game == null) {
            failure(source, "진행 중인 게임 또는 샌드박스가 없습니다.");
            return 0;
        }
        if (!HeroPartyStates.hasActiveHero(game, player.getUUID())) {
            failure(source, "용사를 설치해야 상점을 사용할 수 있습니다.");
            return 0;
        }
        new HeroShopGui(player, game).open();
        return 1;
    }

    private static int heroSkin(CommandSourceStack source, SemionGameManager gameManager)
            throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        gameManager.profile(source.getServer(), player.getUUID(), player.getGameProfile().name());
        new HeroCompanionSkinGui(player, gameManager).open();
        return 1;
    }

    private static int heroQuest(CommandSourceStack source, SemionGameManager gameManager)
            throws CommandSyntaxException {
        SemionGame game = playableGame(source, gameManager);
        if (game == null) {
            failure(source, "진행 중인 게임 또는 샌드박스가 없습니다.");
            return 0;
        }
        gameManager.dialogService().showHeroQuest(source.getPlayerOrException(), game);
        return 1;
    }

    private static int heroParty(CommandSourceStack source, SemionGameManager gameManager)
            throws CommandSyntaxException {
        SemionGame game = playableGame(source, gameManager);
        if (game == null) {
            failure(source, "진행 중인 게임 또는 샌드박스가 없습니다.");
            return 0;
        }
        gameManager.dialogService().showHeroParty(source.getPlayerOrException(), game);
        return 1;
    }

    private static int heroCompanion(CommandSourceStack source, SemionGameManager gameManager, String roleId)
            throws CommandSyntaxException {
        SemionGame game = playableGame(source, gameManager);
        HeroCompanionRole role = HeroCompanionRole.byId(roleId);
        if (game == null || role == null) {
            failure(source, game == null ? "진행 중인 게임 또는 샌드박스가 없습니다." : "알 수 없는 동료입니다.");
            return 0;
        }
        gameManager.dialogService().showHeroCompanionConfirmation(source.getPlayerOrException(), game, role);
        return 1;
    }


    private static int debugTowerDialog(CommandSourceStack source, SemionGameManager gameManager)
            throws CommandSyntaxException {
        gameManager.dialogService().showDebugTowerControl(source.getPlayerOrException());
        success(source, "디버그 타워 설치 창을 열었습니다.");
        return 1;
    }

    private static int sellTower(CommandSourceStack source, SemionGameManager gameManager)
            throws CommandSyntaxException {
        return sellTower(source, gameManager, null);
    }

    private static int sellTower(CommandSourceStack source, SemionGameManager gameManager, GridPosition position)
            throws CommandSyntaxException {
        SemionGame game = playableGame(source, gameManager);
        if (game == null) {
            failure(source, "진행 중인 게임 또는 샌드박스가 없습니다. /semiontd sandbox start를 사용하세요.");
            return 0;
        }

        ServerPlayer player = source.getPlayerOrException();
        ProductionTowerService.SaleResult result = position == null
                ? ProductionTowerService.sellTower(game, player.getUUID(), player.blockPosition())
                : ProductionTowerService.sellTower(game, player.getUUID(), position);
        if (result.result() != TowerSellResult.SUCCESS) {
            failure(source, "타워 판매 실패: " + towerSellFailureMessage(result.result()));
            return 0;
        }

        success(source, "타워를 판매했습니다. 환불 다이아=" + result.refundAmount());
        return 1;
    }


    private static int listTowerUpgrades(CommandSourceStack source, SemionGameManager gameManager)
            throws CommandSyntaxException {
        SemionGame game = playableGame(source, gameManager);
        if (game == null) {
            failure(source, "진행 중인 게임 또는 샌드박스가 없습니다. /semiontd sandbox start를 사용하세요.");
            return 0;
        }

        ServerPlayer player = source.getPlayerOrException();
        List<TowerUpgradeOption> upgrades = ProductionTowerService.availableUpgrades(game, player.getUUID(), player.blockPosition());
        if (upgrades.isEmpty()) {
            failure(source, "해당 위치에 사용 가능한 타워 업그레이드가 없습니다: " + player.blockPosition());
            return 0;
        }

        success(source, "사용 가능한 업그레이드: 위치=" + player.blockPosition());
        for (TowerUpgradeOption option : upgrades) {
            success(source, " - " + option.id()
                    + " => " + option.displayName()
                    + " 다이아비용=" + option.mineralCost());
        }
        return upgrades.size();
    }

    private static LiteralArgumentBuilder<CommandSourceStack> pokerCommand(
            SemionGameManager gameManager) {
        return literal("poker")
                .then(argument("x", IntegerArgumentType.integer())
                        .then(argument("y", IntegerArgumentType.integer())
                                .then(argument("z", IntegerArgumentType.integer())
                                        .then(argument("token", StringArgumentType.word())
                                                .executes(context -> pokerAction(context, gameManager, null))
                                                .then(argument("amount", DoubleArgumentType.doubleArg(200, 1000))
                                                        .executes(context -> pokerAction(context, gameManager,
                                                                DoubleArgumentType.getDouble(context, "amount"))))))));
    }

    private static int pokerAction(CommandContext<CommandSourceStack> context,
                                   SemionGameManager gameManager, Double amount) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayerOrException();
        SemionGame game = playableGame(source, gameManager);
        GridPosition position = new GridPosition(IntegerArgumentType.getInteger(context, "x"),
                IntegerArgumentType.getInteger(context, "y"), IntegerArgumentType.getInteger(context, "z"));
        UUID token;
        try {
            token = UUID.fromString(StringArgumentType.getString(context, "token"));
        } catch (IllegalArgumentException invalidToken) {
            failure(source, "유효하지 않은 포커 테이블입니다. 타워 상세 창을 다시 여세요.");
            return 0;
        }
        if (game == null) {
            failure(source, "진행 중인 게임 또는 샌드박스가 없습니다.");
            return 0;
        }
        if (amount == null) {
            Tower tower = game.playerLane(player.getUUID()).map(lane -> lane.towerAt(position)).orElse(null);
            if (!(tower instanceof PokerTableTower poker)
                    || !poker.betToken().equals(token)
                    || ProductionTowerService.availableUpgrades(game, player.getUUID(), position).isEmpty()) {
                failure(source, "지금은 이 포커 테이블에 베팅할 수 없습니다.");
                return 0;
            }
            PokerTableDialog.show(player, poker,
                    game.players().get(player.getUUID()).economy().diamond());
            return 1;
        }
        if (!Double.isFinite(amount) || amount != Math.rint(amount)) {
            failure(source, "베팅액은 200~1000 사이의 정수여야 합니다.");
            return 0;
        }
        TowerUpgradeResult result = ProductionTowerService.betPoker(game, player.getUUID(), position, token, amount.longValue());
        if (result != TowerUpgradeResult.SUCCESS) {
            failure(source, "포커 베팅 실패: " + towerUpgradeFailureMessage(result));
            return 0;
        }
        return 1;
    }

    private static int upgradeTower(CommandSourceStack source, SemionGameManager gameManager, String upgradeId)
            throws CommandSyntaxException {
        return upgradeTower(source, gameManager, upgradeId, null);
    }

    private static int upgradeTower(
            CommandSourceStack source,
            SemionGameManager gameManager,
            String upgradeId,
            GridPosition position
    ) throws CommandSyntaxException {
        SemionGame game = playableGame(source, gameManager);
        if (game == null) {
            failure(source, "진행 중인 게임 또는 샌드박스가 없습니다. /semiontd sandbox start를 사용하세요.");
            return 0;
        }

        ServerPlayer player = source.getPlayerOrException();
        TowerUpgradeResult result = position == null
                ? ProductionTowerService.upgradeTower(game, player.getUUID(), player.blockPosition(), upgradeId)
                : ProductionTowerService.upgradeTower(game, player.getUUID(), position, upgradeId);
        if (result != TowerUpgradeResult.SUCCESS) {
            failure(source, "타워 업그레이드 실패: " + towerUpgradeFailureMessage(result));
            return 0;
        }

        success(source, "타워 업그레이드가 완료되었습니다.");
        return 1;
    }

    private static int summon(CommandSourceStack source, SemionGameManager gameManager, String summonId)
            throws CommandSyntaxException {
        SemionGame game = playableGame(source, gameManager);
        if (game == null) {
            failure(source, "진행 중인 게임 또는 샌드박스가 없습니다. /semiontd sandbox start를 사용하세요.");
            return 0;
        }

        ServerPlayer player = source.getPlayerOrException();
        if (game.augmentService().showSummonPurchase(game, player, summonId)) {
            return 1;
        }
        SummonResult result = game.summonMonster(player.getUUID(), summonId);
        if (result.type() != SummonResultType.SUCCESS) {
            failure(source, "소환 실패: " + summonFailureMessage(result.type()));
            return 0;
        }

        int scheduledRound = result.scheduledRound().orElse(game.currentRound());
        successMini(source, summonSuccessMarkup(game, result, summonId, game.currentRound(), scheduledRound));
        gameManager.dialogService().showSummonShop(player, game);
        return 1;
    }

    static String towerPlacementSuccessMessage(String towerDisplayName) {
        String normalizedName = towerDisplayName == null || towerDisplayName.isBlank()
                ? "타워"
                : towerDisplayName.trim();
        return normalizedName.endsWith("타워")
                ? normalizedName + "를 소환했습니다"
                : normalizedName + " 타워를 소환했습니다";
    }

    public static String summonSuccessMarkup(
            SemionGame game,
            SummonResult result,
            String summonId,
            int currentRound,
            int scheduledRound
    ) {
        String incomeName = game.summonShop().find(summonId)
                .map(SummonMonsterType::displayName)
                .orElse(summonId);
        return summonSuccessMarkup(incomeName, summonTargetOwnerMarkup(game, result), currentRound, scheduledRound);
    }

    static String summonSuccessMarkup(String incomeName, String targetOwnerMarkup, int currentRound, int scheduledRound) {
        return MINI_MESSAGE.escapeTags(incomeName) + " 이(가) " + targetOwnerMarkup + " 의 라인으로 공격합니다!";
    }

    private static String summonTargetOwnerMarkup(SemionGame game, SummonResult result) {
        TeamId teamId = result.targetTeam().orElse(null);
        Integer laneId = result.targetLaneId().orElse(null);
        if (teamId == null || laneId == null) {
            return MINI_MESSAGE.escapeTags("알 수 없음");
        }
        SemionTeam team = game.teams().get(teamId);
        if (team == null) {
            return MINI_MESSAGE.escapeTags("알 수 없음");
        }
        return team.laneGroup().lane(laneId)
                .map(PlayerLane::ownerPlayer)
                .map(game.players()::get)
                .map(SemionPlayer::name)
                .map(name -> teamColoredNameMarkup(teamId, name))
                .orElseGet(() -> MINI_MESSAGE.escapeTags("알 수 없음"));
    }

    private static String teamColoredNameMarkup(TeamId teamId, String playerName) {
        String color = switch (teamId) {
            case RED -> "red";
            case BLUE -> "blue";
            case GREEN -> "green";
            case YELLOW -> "yellow";
            case PURPLE -> "light_purple";
            case AQUA -> "aqua";
        };
        return "<" + color + ">" + MINI_MESSAGE.escapeTags(playerName) + "</" + color + ">";
    }

    private static int leaderTarget(CommandSourceStack source, SemionGameManager gameManager, String teamName)
            throws CommandSyntaxException {
        SemionGame game = gameManager.activeGame().orElse(null);
        if (game == null) {
            failure(source, "진행 중인 게임이 없습니다.");
            return 0;
        }

        TeamId targetTeam;
        try {
            targetTeam = parseTeam(teamName);
        } catch (IllegalArgumentException exception) {
            failure(source, LeaderTargetResult.INVALID_TARGET_TEAM.message());
            return 0;
        }

        ServerPlayer player = source.getPlayerOrException();
        LeaderTargetResult result = game.setLeaderTarget(player.getUUID(), targetTeam);
        if (result != LeaderTargetResult.SUCCESS) {
            failure(source, result.message());
            return 0;
        }

        success(source, targetTeam.name() + " 팀을 견제 타깃으로 지정했습니다.");
        gameManager.dialogService().showLeaderTargetControl(player, game);
        return 1;
    }

    private static int summons(CommandSourceStack source, SemionGameManager gameManager) throws CommandSyntaxException {
        SemionGame game = playableGame(source, gameManager);
        if (game == null) {
            failure(source, "진행 중인 게임 또는 샌드박스가 없습니다. /semiontd sandbox start를 사용하세요.");
            return 0;
        }

        success(source, "소환 목록:");
        for (SummonMonsterType type : game.summonShop().all()) {
            success(source, " - " + type.id()
                    + " 에메랄드비용=" + type.gasCost()
                    + ", 수입=" + type.incomeGain()
                    + ", 체력=" + Math.round(type.maxHealth()));
        }
        return 1;
    }

    private static com.mojang.brigadier.builder.ArgumentBuilder<CommandSourceStack, ?> incomeTowerPosition(
            com.mojang.brigadier.Command<CommandSourceStack> command
    ) {
        return argument("x", IntegerArgumentType.integer())
                .then(argument("y", IntegerArgumentType.integer())
                        .then(argument("z", IntegerArgumentType.integer())
                                .executes(command)));
    }

    private static GridPosition incomeTowerPosition(com.mojang.brigadier.context.CommandContext<CommandSourceStack> context) {
        return new GridPosition(
                IntegerArgumentType.getInteger(context, "x"),
                IntegerArgumentType.getInteger(context, "y"),
                IntegerArgumentType.getInteger(context, "z")
        );
    }

    private static int incomeTowerDialog(CommandSourceStack source, SemionGameManager gameManager)
            throws CommandSyntaxException {
        SemionGame game = playableGame(source, gameManager);
        if (game == null) {
            failure(source, "진행 중인 게임 또는 샌드박스가 없습니다. /semiontd sandbox start를 사용하세요.");
            return 0;
        }
        gameManager.dialogService().showIncomeTowerShop(source.getPlayerOrException(), game);
        return 1;
    }

    private static int buildIncomeTower(CommandSourceStack source, SemionGameManager gameManager, String unitId)
            throws CommandSyntaxException {
        SemionGame game = playableGame(source, gameManager);
        if (game == null) {
            failure(source, "진행 중인 게임 또는 샌드박스가 없습니다. /semiontd sandbox start를 사용하세요.");
            return 0;
        }
        ServerPlayer player = source.getPlayerOrException();
        IncomeTowerService.Result result = IncomeTowerService.build(game, player.getUUID(), player.blockPosition(), unitId);
        if (result != IncomeTowerService.Result.SUCCESS) {
            failure(source, "인컴 타워 설치 실패: " + result.message());
            return 0;
        }
        String name = IncomeTowerService.unit(game, unitId).map(SummonMonsterType::displayName).orElse(unitId);
        success(source, name + " 인컴 타워를 세웠습니다.");
        return 1;
    }

    private static int upgradeIncomeTower(CommandSourceStack source, SemionGameManager gameManager, GridPosition position)
            throws CommandSyntaxException {
        SemionGame game = playableGame(source, gameManager);
        if (game == null) {
            failure(source, "진행 중인 게임 또는 샌드박스가 없습니다. /semiontd sandbox start를 사용하세요.");
            return 0;
        }
        ServerPlayer player = source.getPlayerOrException();
        IncomeTowerService.Result result = IncomeTowerService.upgrade(game, player.getUUID(), position);
        if (result != IncomeTowerService.Result.SUCCESS) {
            failure(source, "인컴 타워 레벨업 실패: " + result.message());
            return 0;
        }
        success(source, "인컴 타워를 레벨업했습니다.");
        reopenIncomeTower(gameManager, game, player, position);
        return 1;
    }

    private static int sellIncomeTower(CommandSourceStack source, SemionGameManager gameManager, GridPosition position)
            throws CommandSyntaxException {
        SemionGame game = playableGame(source, gameManager);
        if (game == null) {
            failure(source, "진행 중인 게임 또는 샌드박스가 없습니다. /semiontd sandbox start를 사용하세요.");
            return 0;
        }
        ServerPlayer player = source.getPlayerOrException();
        IncomeTowerService.Result result = IncomeTowerService.sell(game, player.getUUID(), position);
        if (result != IncomeTowerService.Result.SUCCESS) {
            failure(source, "인컴 타워 판매 실패: " + result.message());
            return 0;
        }
        success(source, "인컴 타워를 판매했습니다.");
        return 1;
    }

    private static void reopenIncomeTower(SemionGameManager gameManager, SemionGame game, ServerPlayer player, GridPosition position) {
        game.playerLane(player.getUUID())
                .map(lane -> lane.towerAt(position))
                .filter(IncomeTower.class::isInstance)
                .map(IncomeTower.class::cast)
                .ifPresent(tower -> gameManager.dialogService().showIncomeTowerDetails(player, game, tower));
    }

    private static int summonDialog(CommandSourceStack source, SemionGameManager gameManager, int page)
            throws CommandSyntaxException {
        SemionGame game = playableGame(source, gameManager);
        if (game == null) {
            failure(source, "진행 중인 게임 또는 샌드박스가 없습니다. /semiontd sandbox start를 사용하세요.");
            return 0;
        }
        gameManager.dialogService().showSummonShop(source.getPlayerOrException(), game, page);
        success(source, "견제 소환 창을 열었습니다.");
        return 1;
    }

    private static int debugSummonDialog(CommandSourceStack source, SemionGameManager gameManager, int page)
            throws CommandSyntaxException {
        gameManager.dialogService().showDebugSummonShop(source.getPlayerOrException(), page);
        success(source, "디버그 견제 소환 창을 열었습니다.");
        return 1;
    }

    private static int debugBuildGuideVisual(
            CommandSourceStack source,
            SemionGameManager gameManager,
            DebugBuildGuideView view
    ) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        SemionGame game = gameManager.activeGame().orElse(null);
        SemionPlayer semionPlayer = game == null ? null : game.players().get(player.getUUID());
        PlayerLane lane = game == null ? null : game.playerLane(player.getUUID()).orElse(null);
        boolean liveParticipant = game != null && semionPlayer != null && lane != null;

        int currentRound = liveParticipant ? game.currentRound() : 1;
        String jobId = liveParticipant
                ? semionPlayer.job().map(job -> job.id().toString()).orElse("")
                : "semion-td:debug";
        List<BuildAction> actions = liveParticipant
                ? debugBuildGuideActions(game, player.getUUID(), lane, debugTargetPosition(lane, player.blockPosition()))
                : debugBuildGuideActions(currentRound, GridPosition.from(player.blockPosition()));
        UUID id = player.getUUID();
        String playerName = player.getGameProfile().name();
        gameManager.requestBuild(player, () -> saveDebugBuildGuideSamples(gameManager, id, playerName, jobId, currentRound, actions), guide -> {
            if (gameManager.activeGame().orElse(null) != game) {
                return;
            }
            gameManager.trackBuild(player, guide);
            if (liveParticipant) {
                gameManager.buildGuideService().onPreparePhaseStarted(source.getServer(), game, game.currentRound());
            }

            if (view == DebugBuildGuideView.DETAIL) {
                gameManager.dialogService().showBuildGuideDetails(player, guide);
                success(source, "임시 빌드 상세 UI를 열었습니다. 코드=" + guide.code());
            } else if (view == DebugBuildGuideView.TOWER_UI) {
                if (liveParticipant) {
                    gameManager.dialogService().showTowerControl(player, game, gameManager.buildGuideService());
                    success(source, "디버그 빌드 가이드를 추적하고 타워 UI를 열었습니다. 추천 버튼은 파란색으로 표시됩니다. 코드=" + guide.code());
                } else {
                    gameManager.dialogService().showDebugTowerControl(player);
                    success(source, "경기 밖이라 디버그 타워 UI를 열었습니다. 빌드 목록/상세 임시 데이터도 준비했습니다. 코드=" + guide.code());
                }
            } else {
                gameManager.showDebugBuildList(player);
                String suffix = liveParticipant ? " 파티클/라운드 안내도 표시했습니다." : "";
                success(source, "임시 데이터가 들어간 빌드 목록 UI를 열었습니다." + suffix + " 코드=" + guide.code());
            }
        });
        return 1;
    }

    private static BuildGuide saveDebugBuildGuideSamples(
            SemionGameManager gameManager,
            UUID playerId,
            String playerName,
            String jobId,
            int currentRound,
            List<BuildAction> primaryActions
    ) {
        BuildGuide primary = gameManager.buildGuideService().saveDebugGuide(
                "DEBUG1",
                "디버그 추천 빌드",
                playerId,
                playerName,
                jobId,
                currentRound + 3,
                primaryActions
        );
        gameManager.buildGuideService().saveDebugGuide(
                "DEBUG2",
                "초반 인컴 압박 빌드",
                playerId,
                playerName,
                jobId,
                currentRound + 5,
                List.of(
                        BuildAction.towerPlace(currentRound, "sample_income_tower", new GridPosition(2, 64, 2), 75),
                        BuildAction.summon(currentRound, "chicken", 20, 1, currentRound, "BLUE", 1),
                        BuildAction.emeraldProductionUpgrade(currentRound + 1, 2, 50, 1),
                        BuildAction.towerUpgrade(currentRound + 2, "sample_upgrade", new GridPosition(2, 64, 2), 120)
                )
        );
        gameManager.buildGuideService().saveDebugGuide(
                "DEBUG3",
                "방어 안정화 빌드",
                playerId,
                playerName,
                jobId,
                currentRound + 7,
                List.of(
                        BuildAction.towerPlace(currentRound, "sample_guard_tower", new GridPosition(-2, 64, -2), 100),
                        BuildAction.towerPlace(currentRound + 1, "sample_support_tower", new GridPosition(-1, 64, -2), 90),
                        BuildAction.towerUpgrade(currentRound + 2, "sample_guard_upgrade", new GridPosition(-2, 64, -2), 160),
                        BuildAction.summon(currentRound + 3, "piglin", 80, 5, currentRound + 3, "GREEN", 1)
                )
        );
        return primary;
    }

    private static GridPosition debugTargetPosition(PlayerLane lane, BlockPos playerPos) {
        return TowerPlacementPositions.resolveGrid(lane, playerPos)
                .or(() -> TowerPlacementPositions.resolveGrid(lane, BlockPos.containing(lane.laneLayout().positionAt(0.35))))
                .orElseGet(() -> GridPosition.from(BlockPos.containing(lane.laneLayout().positionAt(0.35))));
    }

    private static List<BuildAction> debugBuildGuideActions(
            SemionGame game,
            UUID playerId,
            PlayerLane lane,
            GridPosition targetPosition
    ) {
        ArrayList<BuildAction> actions = new ArrayList<>();
        Tower tower = lane.towerAt(targetPosition);
        if (tower == null) {
            ProductionTowerService.availableTowers(game, playerId).stream()
                    .findFirst()
                    .ifPresentOrElse(
                            entry -> actions.add(BuildAction.towerPlace(
                                    game.currentRound(),
                                    entry.type().id(),
                                    targetPosition,
                                    entry.type().mineralCost()
                            )),
                            () -> actions.add(BuildAction.towerPlace(game.currentRound(), "debug_tower", targetPosition, 0))
                    );
        } else {
            ProductionTowerService.availableUpgrades(game, playerId, tower.position()).stream()
                    .findFirst()
                    .ifPresent(option -> actions.add(BuildAction.towerUpgrade(
                            game.currentRound(),
                            option.id(),
                            tower.position(),
                            option.mineralCost()
                    )));
        }
        game.summonShop().all().stream()
                .findFirst()
                .ifPresent(type -> actions.add(BuildAction.summon(
                        game.currentRound(),
                        type.id(),
                        type.gasCost(),
                        type.incomeGain(),
                        game.currentRound(),
                        "",
                        0
                )));
        actions.add(BuildAction.emeraldProductionUpgrade(game.currentRound(), 1, 0, 1));
        return actions;
    }

    private static List<BuildAction> debugBuildGuideActions(int currentRound, GridPosition targetPosition) {
        return List.of(
                BuildAction.towerPlace(currentRound, "debug_tower", targetPosition, 100),
                BuildAction.summon(currentRound, "chicken", 20, 1, currentRound, "BLUE", 1),
                BuildAction.emeraldProductionUpgrade(currentRound, 1, 50, 1),
                BuildAction.towerUpgrade(currentRound + 1, "debug_upgrade", targetPosition, 125)
        );
    }

    private static int publishBuild(CommandSourceStack source, SemionGameManager gameManager, String title)
            throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        gameManager.publishLastBuild(player, title).whenComplete((guide, error) -> {
            if (player.isRemoved()) {
                return;
            }
            if (error != null) {
                failure(source, "빌드를 저장하지 못했습니다. 잠시 후 다시 시도해 주세요.");
                return;
            }
            if (guide.isEmpty()) {
                failure(source, "저장할 수 있는 마지막 경기 빌드 기록이 없습니다. 경기 종료 후 실제 행동 기록이 있어야 합니다.");
                return;
            }
            success(source, "빌드를 비공개로 저장했습니다: " + guide.get().title() + " 코드=" + guide.get().code() + " /빌드 목록에서 공개로 전환할 수 있습니다.");
        });
        return 1;
    }

    private static int buildListDialog(CommandSourceStack source, SemionGameManager gameManager)
            throws CommandSyntaxException {
        gameManager.showBuildList(source.getPlayerOrException());
        return 1;
    }

    private static int buildListDialog(CommandSourceStack source, SemionGameManager gameManager, int publicPage, int myPage)
            throws CommandSyntaxException {
        gameManager.showBuildList(source.getPlayerOrException(), publicPage, myPage);
        return 1;
    }

    private static int trackBuild(CommandSourceStack source, SemionGameManager gameManager, String code)
            throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        UUID id = player.getUUID();
        gameManager.requestBuild(player, () -> gameManager.buildGuideService().find(code).filter(g -> g.viewableBy(id)), guide -> {
            if (guide.isEmpty()) {
                failure(source, "빌드 코드를 찾을 수 없습니다: " + code);
                return;
            }
            gameManager.trackBuild(player, guide.get());
            success(source, "빌드 추적을 시작했습니다: " + guide.get().title() + " 코드=" + guide.get().code());
            gameManager.showBuildList(player);
        });
        return 1;
    }

    private static int clearTrackedBuild(CommandSourceStack source, SemionGameManager gameManager)
            throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        gameManager.clearTrackedBuild(player);
        success(source, "현재 추적 중인 빌드를 해제했습니다.");
        gameManager.showBuildList(player);
        return 1;
    }

    private static int showBuildDetails(CommandSourceStack source, SemionGameManager gameManager, String code)
            throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        UUID id = player.getUUID();
        gameManager.requestBuild(player, () -> gameManager.buildGuideService().findViewable(code, id), guide -> {
            if (guide.isEmpty()) {
                failure(source, "빌드 코드를 찾을 수 없습니다: " + code);
                return;
            }
            gameManager.dialogService().showBuildGuideDetails(player, guide.get());
        });
        return 1;
    }

    private static int setBuildVisibility(CommandSourceStack source, SemionGameManager gameManager, String code, String visibility)
            throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        gameManager.setBuildVisibility(player, code, visibility).whenComplete((guide, error) -> {
            if (source.getServer().getPlayerList().getPlayer(player.getUUID()) != player) {
                return;
            }
            if (error != null || guide.isEmpty()) {
                failure(source, error != null ? "빌드 공개 상태를 저장하지 못했습니다." : "내 빌드가 아니거나 빌드 코드를 찾을 수 없습니다: " + code);
                return;
            }
            success(source, guide.get().isPublic() ? "빌드를 공개했습니다: " + guide.get().title() : "빌드를 비공개로 전환했습니다: " + guide.get().title());
            gameManager.dialogService().showBuildGuideDetails(player, guide.get());
        });
        return 1;
    }

    private static int deleteBuild(CommandSourceStack source, SemionGameManager gameManager, String code)
            throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        gameManager.deleteBuild(player, code).whenComplete((deleted, error) -> {
            if (source.getServer().getPlayerList().getPlayer(player.getUUID()) != player) {
                return;
            }
            if (error != null || !deleted) {
                failure(source, error != null ? "빌드를 삭제하지 못했습니다." : "내 빌드가 아니거나 빌드 코드를 찾을 수 없습니다: " + code);
                return;
            }
            success(source, "빌드를 삭제했습니다: " + code);
            gameManager.showBuildList(player);
        });
        return 1;
    }

    private static int killBoss(CommandSourceStack source, SemionGameManager gameManager, String teamName) {
        SemionGame game = gameManager.activeGame().orElse(null);
        if (game == null) {
            failure(source, "진행 중인 게임이 없습니다.");
            return 0;
        }

        TeamId teamId;
        try {
            teamId = parseTeam(teamName);
        } catch (IllegalArgumentException exception) {
            failure(source, "알 수 없는 팀입니다: " + teamName + ". RED, BLUE, GREEN, YELLOW, PURPLE, AQUA 중 하나를 사용하세요.");
            return 0;
        }

        boolean killed = game.killBoss(source.getServer(), teamId);
        if (!killed) {
            failure(source, "보스 처치 실패: 팀=" + teamId);
            return 0;
        }

        success(source, "보스를 처치했습니다: 팀=" + teamId);
        return 1;
    }

    private static TeamId parseTeam(String teamName) {
        return TeamId.valueOf(teamName.toUpperCase());
    }

    private static Identifier parseJobId(String rawJobId) {
        Identifier parsed = Identifier.tryParse(rawJobId);
        if (parsed != null && rawJobId.contains(":")) {
            return parsed;
        }
        Identifier defaulted = Identifier.tryBuild(SemionTd.MOD_ID, rawJobId);
        if (defaulted == null) {
            throw new IllegalArgumentException("잘못된 직업 ID입니다: " + rawJobId);
        }
        return defaulted;
    }

    private static TraitSlot parseTraitSlot(String rawSlot) {
        return switch (rawSlot.toLowerCase()) {
            case "primary", "main", "주특성" -> TraitSlot.PRIMARY;
            case "secondary", "sub", "부특성" -> TraitSlot.SECONDARY;
            default -> throw new IllegalArgumentException("잘못된 특성 슬롯입니다: " + rawSlot + ". primary 또는 secondary를 사용하세요.");
        };
    }

    private static Identifier parseTraitId(String rawTraitId) {
        Identifier parsed = Identifier.tryParse(rawTraitId);
        if (parsed != null && rawTraitId.contains(":")) {
            return parsed;
        }
        Identifier defaulted = Identifier.tryBuild(SemionTd.MOD_ID, rawTraitId);
        if (defaulted == null) {
            throw new IllegalArgumentException("잘못된 특성 ID입니다: " + rawTraitId);
        }
        return defaulted;
    }

    private static String traitName(Identifier traitId) {
        return TraitRegistry.find(traitId)
                .map(trait -> trait.displayName().getString())
                .orElse(traitId.toString());
    }

    private static String traitSelectionFailureMessage(TraitSelectionSession.SelectionResult result, Identifier traitId) {
        return switch (result) {
            case NOT_PARTICIPANT -> "현재 특성 선택 대상 참가자가 아닙니다.";
            case UNKNOWN_TRAIT -> "알 수 없는 특성입니다: " + traitId + ". /semiontd trait list를 확인하세요.";
            case DUPLICATE_TRAIT -> "같은 특성은 주특성/부특성에 동시에 선택할 수 없습니다: " + traitId;
            case STARTED -> "게임 시작 후에는 특성을 변경할 수 없습니다.";
            case DISABLED -> "특성 기능은 현재 비활성화되어 있습니다.";
            case SELECTED -> "특성을 선택했습니다.";
        };
    }

    private static boolean ensureTraitsEnabled(CommandSourceStack source, SemionGameManager gameManager) {
        if (!gameManager.traitsEnabled()) {
            failure(source, "특성 기능은 현재 비활성화되어 있습니다.");
            return false;
        }
        return true;
    }

    private static boolean ensureWaitingSetup(CommandSourceStack source, SemionGame game, String action) {
        if (!game.canConfigureRoster()) {
            failure(source, "참가자 확정 후에는 해당 작업을 할 수 없습니다: " + action);
            return false;
        }
        return true;
    }

    private static SemionGame activeWaitingGame(
            CommandSourceStack source,
            SemionGameManager gameManager,
            String action
    ) {
        SemionGame game = gameManager.activeGame().orElse(null);
        if (game == null) {
            failure(source, "열린 로비가 없습니다. 먼저 /semiontd create를 실행하세요.");
            return null;
        }
        if (gameManager.startCountdownActive()) {
            failure(source, "시작 카운트다운이 이미 진행 중입니다.");
            return null;
        }
        if (!ensureWaitingSetup(source, game, action)) {
            return null;
        }
        return game;
    }

    private static String startCountdownFailureMessage(SemionGameManager.StartCountdownResult result) {
        return switch (result) {
            case NO_ACTIVE_GAME -> "열린 로비가 없습니다. 먼저 /semiontd create를 실행하세요.";
            case NOT_WAITING -> "참가자 확정 후에는 게임 시작 카운트다운을 시작할 수 없습니다.";
            case ALREADY_PENDING -> "시작 카운트다운이 이미 진행 중입니다.";
            case PRELOAD_FAILED -> "게임 시작 전 맵 프리로드에 실패했습니다.";
            case SCHEDULED -> "시작 카운트다운을 시작했습니다.";
        };
    }

    private static Optional<ParticipantSelectionPlan> buildSelectionPlan(
            CommandSourceStack source,
            SemionGameManager gameManager,
            SemionGame game
    ) {
        VanillaTeamBridge.ensureTeams(source.getServer());
        List<StartCandidate> candidates = new ArrayList<>();
        for (ServerPlayer player : source.getServer().getPlayerList().getPlayers()) {
            candidates.add(new StartCandidate(
                    player.getUUID(),
                    player.getGameProfile().name(),
                    gameManager.ratingProfile(player.getUUID())
                            .map(PlayerRatingProfile::displayElo)
                            .orElse(PlayerRatingProfile.INITIAL_DISPLAY_ELO)
            ));
        }
        return ParticipantSelectionService.selectReady(
                candidates,
                game.readyPlayerIds(),
                gameManager.matchMode(),
                gameManager.nextMatchPriorityPlayerIds(),
                gameManager.teamEloMatchmakingEnabled()
        );
    }

    private static void applyPlanToVanillaTeams(CommandSourceStack source, ParticipantSelectionPlan plan) {
        VanillaTeamBridge.ensureTeams(source.getServer());
        for (AssignedParticipant participant : plan.activeParticipants()) {
            ServerPlayer player = source.getServer().getPlayerList().getPlayer(participant.uuid());
            if (player != null) {
                VanillaTeamBridge.assignPlayer(source.getServer(), player, participant.teamId());
            }
        }
        for (ServerPlayer player : source.getServer().getPlayerList().getPlayers()) {
            if (plan.spectatorIds().contains(player.getUUID())) {
                VanillaTeamBridge.assignSpectator(source.getServer(), player);
            }
        }
    }

    private static void assignUnreadyPlayersToSpectatorTeam(
            CommandSourceStack source,
            SemionGame game,
            ParticipantSelectionPlan plan
    ) {
        java.util.Set<UUID> selectedIds = new java.util.HashSet<>();
        for (AssignedParticipant participant : plan.activeParticipants()) {
            selectedIds.add(participant.uuid());
        }
        selectedIds.addAll(plan.spectatorIds());

        for (ServerPlayer player : source.getServer().getPlayerList().getPlayers()) {
            UUID playerId = player.getUUID();
            if (!game.readyPlayerIds().contains(playerId) && !selectedIds.contains(playerId)) {
                VanillaTeamBridge.assignSpectator(source.getServer(), player);
            }
        }
    }

    private static long nextGasUpgradeCost(SemionGame game, PlayerEconomy economy) {
        var gasProduction = game.economyConfig().gasProduction();
        if (economy.gasProductionUpgradeCount() >= gasProduction.maxUpgradeCount()) {
            return -1;
        }
        return gasProduction.upgradeCost(economy.gasProductionUpgradeCount());
    }

    private static String formatTowerLimitPurchaseCost(long diamondCost, long emeraldCost) {
        if (diamondCost < 0 || emeraldCost < 0) {
            return "최대";
        }
        return diamondCost + " 다이아 + " + emeraldCost + " 에메랄드";
    }

    private static String placementFailureMessage(TowerPlacementResult result) {
        return switch (result) {
            case INVALID_PHASE -> "준비 단계에서만 설치할 수 있습니다";
            case PLAYER_NOT_IN_GAME -> "현재 경기 참가자가 아닙니다";
            case PLAYER_TEAM_ELIMINATED -> "소속 팀이 탈락했습니다";
            case UNKNOWN_LANE -> "활성화된 라인이 아닙니다";
            case UNKNOWN_TOWER -> "알 수 없는 타워입니다";
            case TOWER_NOT_ALLOWED -> "현재 직업으로 사용할 수 없는 타워입니다";
            case OUTSIDE_LANE_AREA -> "lane_path 영역 안에서 실행하세요";
            case OCCUPIED -> "이미 타워가 있는 위치입니다";
            case TOWER_LIMIT_REACHED -> "타워 설치 제한에 도달했습니다";
            case NOT_ENOUGH_MINERAL -> "다이아가 부족합니다";
            case SUCCESS -> "성공";
        };
    }

    private static String towerUpgradeFailureMessage(TowerUpgradeResult result) {
        return switch (result) {
            case INVALID_PHASE -> "준비 단계에서만 업그레이드할 수 있습니다";
            case PLAYER_NOT_IN_GAME -> "현재 경기 참가자가 아닙니다";
            case PLAYER_TEAM_ELIMINATED -> "소속 팀이 탈락했습니다";
            case UNKNOWN_LANE -> "활성화된 라인이 아닙니다";
            case NO_TOWER_AT_POSITION -> "해당 위치에 타워가 없습니다";
            case TOWER_NOT_OWNED -> "자신이 설치한 타워만 업그레이드할 수 있습니다";
            case TOWER_NOT_UPGRADABLE -> "사용 가능한 진화 경로가 없습니다";
            case UNKNOWN_UPGRADE -> "해당 타워에 없는 업그레이드 ID입니다";
            case UNKNOWN_TARGET_TYPE -> "타워 진화 대상 타입이 등록되지 않았습니다";
            case TOWER_NOT_ALLOWED -> "현재 직업으로 사용할 수 없는 타워입니다";
            case UPGRADE_REQUIREMENTS_NOT_MET -> "이 업그레이드의 추가 조건을 충족하지 못했습니다.";
            case TOWER_LIMIT_REACHED -> "업그레이드에 필요한 타워 수가 부족합니다";
            case NOT_ENOUGH_MINERAL -> "다이아가 부족합니다";
            case NOT_ENOUGH_ADV_EXPERIENCE -> "주민 ADV 경험치가 부족합니다";
            case SUCCESS -> "성공";
        };
    }

    private static String towerSellFailureMessage(TowerSellResult result) {
        return switch (result) {
            case SUCCESS -> "성공";
            case INVALID_PHASE -> "현재 단계에서는 판매할 수 없습니다.";
            case PLAYER_NOT_IN_GAME -> "현재 게임 참가자가 아닙니다.";
            case PLAYER_TEAM_ELIMINATED -> "탈락한 팀은 판매할 수 없습니다.";
            case UNKNOWN_LANE -> "담당 라인을 찾을 수 없습니다.";
            case NO_TOWER_AT_POSITION -> "현재 위치에 판매할 타워가 없습니다.";
            case TOWER_NOT_OWNED -> "자신이 설치한 타워만 판매할 수 있습니다.";
            case TOWER_NOT_SELLABLE -> "이 타워는 판매할 수 없습니다.";
        };
    }

    private static String summonFailureMessage(SummonResultType result) {
        return switch (result) {
            case INVALID_PHASE -> "준비 단계 또는 웨이브 중에만 구매할 수 있습니다";
            case PLAYER_NOT_IN_GAME -> "현재 경기 참가자가 아닙니다";
            case PLAYER_TEAM_ELIMINATED -> "소속 팀이 탈락했습니다";
            case UNKNOWN_SUMMON -> "알 수 없는 소환 ID입니다";
            case SUMMON_NOT_ALLOWED_BY_JOB -> "현재 직업은 해당 소환을 사용할 수 없습니다";
            case AUGMENT_CONTRACT_UNAVAILABLE -> "현재 구매에는 증강 계약을 적용할 수 없습니다. 계약과 구매 조건을 다시 확인하세요";
            case NOT_ENOUGH_GAS -> "에메랄드가 부족합니다";
            case NO_TARGET_TEAM -> "공격할 수 있는 상대 팀이 없습니다";
            case NO_TARGET_LANE -> "대상 팀에 활성화된 라인이 없습니다";
            case NO_ACTIVE_GAME -> "진행 중인 게임이 없습니다";
            case SUCCESS -> "성공";
        };
    }
}
