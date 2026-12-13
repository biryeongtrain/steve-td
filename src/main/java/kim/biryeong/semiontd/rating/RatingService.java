package kim.biryeong.semiontd.rating;

import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import kim.biryeong.semiontd.SemionTd;
import kim.biryeong.semiontd.game.MatchId;
import kim.biryeong.semiontd.game.MatchParticipantResult;
import kim.biryeong.semiontd.game.MatchResult;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.game.TeamMatchResult;
import kim.biryeong.semiontd.persistence.AppliedMatchRepository;
import kim.biryeong.semiontd.persistence.FileAppliedMatchRepository;
import kim.biryeong.semiontd.persistence.FileRatingEventRepository;
import kim.biryeong.semiontd.persistence.FileRatingRepository;
import kim.biryeong.semiontd.persistence.PersistenceException;
import kim.biryeong.semiontd.persistence.RatingEventRepository;
import kim.biryeong.semiontd.persistence.RatingRepository;
import net.minecraft.server.MinecraftServer;

public final class RatingService {
    private static final String RATING_SUBSYSTEM = "rating";

    private final RatingRepository ratingRepository;
    private final RatingEventRepository ratingEventRepository;
    private final AppliedMatchRepository appliedMatchRepository;
    private final RatingCalculator ratingCalculator;
    private final RatingConfig ratingConfig;
    private final RatingEligibilityPolicy eligibilityPolicy;

    public RatingService(Path configDir) {
        this(
                new FileRatingRepository(configDir == null ? null : configDir.resolve("ratings.json")),
                new FileRatingEventRepository(configDir == null ? null : configDir.resolve("rating-events.json")),
                new FileAppliedMatchRepository(configDir == null ? null : configDir.resolve("rating-applied-matches.json")),
                RatingConfig.defaultConfig()
        );
    }

    public RatingService(
            RatingRepository ratingRepository,
            RatingEventRepository ratingEventRepository,
            AppliedMatchRepository appliedMatchRepository,
            RatingCalculator ratingCalculator
    ) {
        this(
                ratingRepository,
                ratingEventRepository,
                appliedMatchRepository,
                ratingCalculator,
                RatingConfig.defaultConfig(),
                new RatingEligibilityPolicy(RatingConfig.defaultConfig())
        );
    }

    public RatingService(
            RatingRepository ratingRepository,
            RatingEventRepository ratingEventRepository,
            AppliedMatchRepository appliedMatchRepository
    ) {
        this(ratingRepository, ratingEventRepository, appliedMatchRepository, RatingConfig.defaultConfig());
    }

    public RatingService(
            RatingRepository ratingRepository,
            RatingEventRepository ratingEventRepository,
            AppliedMatchRepository appliedMatchRepository,
            RatingConfig ratingConfig
    ) {
        this(
                ratingRepository,
                ratingEventRepository,
                appliedMatchRepository,
                new EloRatingCalculator(ratingConfig),
                ratingConfig == null ? RatingConfig.defaultConfig() : ratingConfig,
                new RatingEligibilityPolicy(ratingConfig == null ? RatingConfig.defaultConfig() : ratingConfig)
        );
    }

    public RatingService(
            RatingRepository ratingRepository,
            RatingEventRepository ratingEventRepository,
            AppliedMatchRepository appliedMatchRepository,
            RatingCalculator ratingCalculator,
            RatingConfig ratingConfig,
            RatingEligibilityPolicy eligibilityPolicy
    ) {
        this.ratingRepository = ratingRepository;
        this.ratingEventRepository = ratingEventRepository;
        this.appliedMatchRepository = appliedMatchRepository;
        this.ratingCalculator = ratingCalculator;
        this.ratingConfig = ratingConfig == null ? RatingConfig.defaultConfig() : ratingConfig;
        this.eligibilityPolicy = eligibilityPolicy == null ? new RatingEligibilityPolicy(this.ratingConfig) : eligibilityPolicy;
    }

    public RatingMatchResult applyMatchResult(MinecraftServer server, MatchResult matchResult) {
        return applyMatchResult(matchResult);
    }

    public synchronized RatingMatchResult applyMatchResult(MatchResult matchResult) {
        if (appliedMatchRepository.hasApplied(matchResult.matchId(), RATING_SUBSYSTEM)) {
            return ratingEventRepository.findMatchResult(matchResult.matchId())
                    .orElseGet(() -> RatingMatchResult.empty(matchResult.matchId()));
        }
        Optional<RatingMatchResult> existingEvent = ratingEventRepository.findMatchResult(matchResult.matchId());
        if (existingEvent.isPresent()) {
            persistProfiles(existingEvent.get(), matchResult.matchId(), true);
            appliedMatchRepository.markApplied(matchResult.matchId(), RATING_SUBSYSTEM, System.currentTimeMillis());
            return existingEvent.get();
        }
        String skippedReason = eligibilityPolicy.skippedReason(matchResult);
        if (!skippedReason.isEmpty()) {
            SemionTd.LOGGER.info("Skipping rating for match {}: {}.", matchResult.matchId(), skippedReason);
            return RatingMatchResult.empty(matchResult.matchId());
        }
        if (hasProfileAlreadyUpdatedForMatch(matchResult)) {
            SemionTd.LOGGER.error(
                    "Rating profile for match {} already exists but no rating event was found. Manual repair is required before retrying rating application.",
                    matchResult.matchId()
            );
            throw new PersistenceException(
                    "Rating profile for match " + matchResult.matchId()
                            + " already exists without a rating event; refusing to mark the match applied."
            );
        }

        RatingMatchInput input = new RatingMatchInput(
                matchResult.matchId(),
                matchResult.endedAtEpochMillis(),
                participants(matchResult)
        );
        RatingMatchResult ratingResult = ratingCalculator.calculate(input);
        ratingEventRepository.saveMatchResult(ratingResult);
        persistProfiles(ratingResult, matchResult.matchId(), false);
        if (!appliedMatchRepository.markApplied(matchResult.matchId(), RATING_SUBSYSTEM, System.currentTimeMillis())) {
            SemionTd.LOGGER.warn("Rating was persisted but applied marker already existed for match {}.", matchResult.matchId());
        }
        return ratingResult;
    }

    private void persistProfiles(RatingMatchResult ratingResult, MatchId matchId, boolean replayExistingEvent) {
        for (RatingAdjustment adjustment : ratingResult.adjustments()) {
            Optional<PlayerRatingProfile> current = ratingRepository.findProfile(adjustment.playerId());
            if (current.isPresent() && current.get().lastUpdatedMatchId() != null) {
                if (matchId.equals(current.get().lastUpdatedMatchId())) {
                    continue;
                }
                if (replayExistingEvent) {
                    SemionTd.LOGGER.warn(
                            "Skipping rating event replay for player {} and match {} because the current profile already references newer/different match {}.",
                            adjustment.playerId(),
                            matchId,
                            current.get().lastUpdatedMatchId()
                    );
                    continue;
                }
            }
            ratingRepository.saveProfile(adjustment.playerId(), adjustment.after());
        }
    }

    public Optional<PlayerRatingProfile> profile(UUID playerId) {
        return ratingRepository.findProfile(playerId);
    }

    public List<PlayerRatingProfile> topProfiles() {
        return topProfiles(ratingConfig.leaderboardLimit());
    }

    public List<PlayerRatingProfile> topProfiles(int limit) {
        if (limit <= 0) {
            return List.of();
        }
        int boundedLimit = Math.min(100, limit);
        return ranked(ratingRepository.findAllProfiles(), boundedLimit);
    }

    public View snapshot() {
        var profiles = Map.copyOf(ratingRepository.findAllProfiles());
        return new View(profiles, ranked(profiles, 100));
    }

    public record View(Map<UUID, PlayerRatingProfile> profiles, List<PlayerRatingProfile> leaderboard) {
        public Optional<PlayerRatingProfile> profile(UUID id) {
            return Optional.ofNullable(profiles.get(id));
        }

        public List<PlayerRatingProfile> top(int limit) {
            return leaderboard.subList(0, Math.clamp(limit, 0, leaderboard.size()));
        }
    }

    private static List<PlayerRatingProfile> ranked(Map<UUID, PlayerRatingProfile> profiles, int boundedLimit) {
        return profiles.values().stream()
                .filter(profile -> profile.gamesPlayed() > 0)
                .sorted(Comparator
                        .comparingInt(PlayerRatingProfile::displayElo).reversed()
                        .thenComparing(Comparator.comparingInt(PlayerRatingProfile::gamesPlayed).reversed())
                        .thenComparing(Comparator.comparingLong(PlayerRatingProfile::updatedAtEpochMillis).reversed())
                        .thenComparing(PlayerRatingProfile::lastKnownName, String.CASE_INSENSITIVE_ORDER))
                .limit(boundedLimit)
                .toList();
    }

    public RatingConfig ratingConfig() {
        return ratingConfig;
    }

    private List<RatingParticipant> participants(MatchResult matchResult) {
        return eligibilityPolicy.ratingParticipants(matchResult).stream()
                .map(participant -> participant(matchResult, participant))
                .toList();
    }

    private boolean hasProfileAlreadyUpdatedForMatch(MatchResult matchResult) {
        for (MatchParticipantResult participant : eligibilityPolicy.ratingParticipants(matchResult)) {
            Optional<PlayerRatingProfile> profile = ratingRepository.findProfile(participant.playerId());
            if (profile.map(existing -> matchResult.matchId().equals(existing.lastUpdatedMatchId())).orElse(false)) {
                return true;
            }
        }
        return false;
    }

    private RatingParticipant participant(MatchResult matchResult, MatchParticipantResult participant) {
        PlayerRatingProfile profile = ratingRepository.findProfile(participant.playerId())
                .orElseGet(() -> PlayerRatingProfile.initial(participant.playerId(), participant.playerName(), ratingConfig));
        return new RatingParticipant(
                participant.playerId(),
                participant.playerName(),
                participant.teamId(),
                participant.winner(),
                profile,
                placementScore(matchResult, participant.teamId()),
                participant.stats()
        );
    }

    private static double placementScore(MatchResult matchResult, TeamId teamId) {
        int teamCount = (int) matchResult.teamResults().stream()
                .map(TeamMatchResult::teamId)
                .distinct()
                .count();
        return matchResult.teamResults().stream()
                .filter(teamResult -> teamResult.teamId() == teamId)
                .findFirst()
                .map(teamResult -> placementScore(teamResult.placement(), teamCount))
                .orElse(matchResult.winningTeams().contains(teamId) ? 1.0 : 0.0);
    }

    private static double placementScore(int placement, int teamCount) {
        if (teamCount <= 2) {
            return placement <= 1 ? 1.0 : 0.0;
        }
        if (teamCount == 3) {
            return switch (placement) {
                case 1 -> 1.0;
                case 2 -> 0.5;
                default -> 0.0;
            };
        }
        if (teamCount == 4) {
            return switch (placement) {
                case 1 -> 1.0;
                case 2 -> 0.9;
                case 3 -> 0.1;
                default -> 0.0;
            };
        }
        return switch (placement) {
            case 1 -> 1.0;
            case 2 -> 0.9;
            case 3 -> 0.5;
            case 4 -> 0.1;
            default -> 0.0;
        };
    }
}
