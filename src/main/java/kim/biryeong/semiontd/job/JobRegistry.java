package kim.biryeong.semiontd.job;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import kim.biryeong.semiontd.config.JobAvailabilityConfig;
import net.minecraft.resources.Identifier;

public final class JobRegistry {
    private static final Map<Identifier, SemionJob> JOBS = new LinkedHashMap<>();
    private static final Set<Identifier> OFFICIAL_BUILDER_IDS = Set.of(
            VillagerTowerJob.ID,
            VillagerAdvTowerJob.ID,
            UndeadTowerJob.ID,
            AnimalTowerJob.ID,
            WarlockTowerJob.ID,
            LegionTowerJob.ID,
            ResonanceTowerJob.ID,
            IllagerTowerJob.ID,
            NetherTowerJob.ID,
            EndTowerJob.ID,
            OceanTowerJob.ID,
            AncientCityTowerJob.ID,
            HeroPartyTowerJob.ID,
            SuccubusTowerJob.ID
    );
    private static final Set<Identifier> EXPERIMENTAL_BUILDER_IDS = Set.of(
            AnimalAdvTowerJob.ID, UndeadAdvTowerJob.ID, QueenAdvTowerJob.ID, InsectAdvTowerJob.ID
    );
    private static final SemionJob DEFAULT_JOB = register(new DefaultJob());
    private static JobAvailabilityConfig availability = JobAvailabilityConfig.defaultConfig();

    static {
        registerBuiltIns();
    }

    private JobRegistry() {
    }

    public static synchronized SemionJob defaultJob() {
        return DEFAULT_JOB;
    }

    public static synchronized SemionJob register(SemionJob job) {
        Objects.requireNonNull(job, "job");
        SemionJob previous = JOBS.putIfAbsent(job.id(), job);
        if (previous != null) {
            throw new IllegalArgumentException("Duplicate job id: " + job.id());
        }
        return job;
    }

    public static synchronized SemionJob registerIfAbsent(SemionJob job) {
        Objects.requireNonNull(job, "job");
        SemionJob existing = JOBS.putIfAbsent(job.id(), job);
        return existing == null ? job : existing;
    }

    public static synchronized void registerBuiltIns() {
        registerIfAbsent(new VillagerTowerJob());
        registerIfAbsent(new VillagerAdvTowerJob());
        registerIfAbsent(new UndeadTowerJob());
        registerIfAbsent(new AnimalTowerJob());
        registerIfAbsent(new WarlockTowerJob());
        registerIfAbsent(new LegionTowerJob());
        registerIfAbsent(new ResonanceTowerJob());
        registerIfAbsent(new IllagerTowerJob());
        registerIfAbsent(new NetherTowerJob());
        registerIfAbsent(new EndTowerJob());
        registerIfAbsent(new OceanTowerJob());
        registerIfAbsent(new AncientCityTowerJob());
        registerIfAbsent(new AdversaryTowerJob());
        registerIfAbsent(new MageTowerJob());
        registerIfAbsent(new EngineerTowerJob());
        registerIfAbsent(new InsectTowerJob());
        registerIfAbsent(new FutureAgencyTowerJob());
        registerIfAbsent(new QueenTowerJob());
        registerIfAbsent(new HeroPartyTowerJob());
        registerIfAbsent(new AtlantisTowerJob());
        registerIfAbsent(new PlantTowerJob());
        registerIfAbsent(new ArmyTowerJob());
        registerIfAbsent(new ThunderTowerJob());
        registerIfAbsent(new DemonLordTowerJob());
        registerIfAbsent(new GambleTowerJob());
        registerIfAbsent(new SuccubusTowerJob());
        registerIfAbsent(new BodyTowerJob());
        registerIfAbsent(new PetTowerJob());
        registerIfAbsent(new DeveloperTowerJob());
        registerIfAbsent(new FrostTowerJob());
        registerIfAbsent(new PirateTowerJob());
        registerIfAbsent(new BlueprintTowerJob());
        registerIfAbsent(new FantasyTowerJob());
        registerIfAbsent(new AnimalAdvTowerJob());
        registerIfAbsent(new UndeadAdvTowerJob());
        registerIfAbsent(new QueenAdvTowerJob());
        registerIfAbsent(new InsectAdvTowerJob());
    }

    public static synchronized Optional<SemionJob> find(Identifier id) {
        return Optional.ofNullable(JOBS.get(id));
    }

    public static synchronized void configureAvailability(JobAvailabilityConfig config) {
        availability = config == null ? JobAvailabilityConfig.defaultConfig() : config;
    }

    public static synchronized boolean isEnabled(Identifier id) {
        return DEFAULT_JOB.id().equals(id) || availability.isEnabled(id);
    }

    public static synchronized boolean isEnabled(SemionJob job) {
        return job != null && isEnabled(job.id());
    }

    public static synchronized Collection<SemionJob> all() {
        return List.copyOf(JOBS.values());
    }

    public enum Category {
        OFFICIAL("공식 빌더"),
        CREATIVE("창작 빌더"),
        EXPERIMENTAL("실험 빌더");

        private final String label;

        Category(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }

        public List<SemionJob> builders() {
            return all().stream().filter(job -> job != DEFAULT_JOB && categoryOf(job) == this).toList();
        }
    }

    public static Category categoryOf(SemionJob job) {
        if (OFFICIAL_BUILDER_IDS.contains(job.id())) return Category.OFFICIAL;
        if (EXPERIMENTAL_BUILDER_IDS.contains(job.id())) return Category.EXPERIMENTAL;
        return Category.CREATIVE;
    }

    public static List<SemionJob> officialBuilders() {
        return Category.OFFICIAL.builders();
    }

    public static List<SemionJob> creativeBuilders() {
        return Category.CREATIVE.builders();
    }

    public static List<SemionJob> experimentalBuilders() {
        return Category.EXPERIMENTAL.builders();
    }
}
