package kim.biryeong.semiontd.map;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import kim.biryeong.semiontd.SemionTd;
import net.fabricmc.fabric.api.resource.v1.DataResourceLoader;
import net.fabricmc.fabric.api.resource.v1.DataResourceStore;
import net.minecraft.core.HolderLookup;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.ResourceManager;
import xyz.nucleoid.map_templates.MapTemplate;
import xyz.nucleoid.map_templates.MapTemplateSerializer;

/** Read-only templates shared by the temporary worlds of one data pack generation. */
public final class MapTemplates {
    private static final DataResourceStore.Key<MapTemplates> KEY = new DataResourceStore.Key<>();
    private static final Identifier LOBBY = Identifier.fromNamespaceAndPath(SemionTd.MOD_ID, "lobby");
    private final Map<Identifier, MapTemplate> templates = new ConcurrentHashMap<>();

    private MapTemplates() {}

    public static void register(Supplier<String> arena) {
        DataResourceLoader.get().registerReloadListener(Identifier.fromNamespaceAndPath(SemionTd.MOD_ID, "maps"),
                registries -> (state, prepare, barrier, apply) -> CompletableFuture.supplyAsync(() -> {
                    var maps = new MapTemplates();
                    maps.prepare(state.resourceManager(), registries, LOBBY);
                    maps.prepareArena(state.resourceManager(), registries, arena.get());
                    return maps;
                }, prepare).thenCompose(barrier::wait).thenAcceptAsync(maps ->
                        state.get(DataResourceLoader.DATA_RESOURCE_STORE_KEY).put(KEY, maps), apply));
    }

    public static MapTemplates current(MinecraftServer server) {
        return ((DataResourceStore) server).getOrThrow(KEY);
    }

    /** A config reload may select another arena without reloading the data packs. */
    public void prepareArena(ResourceManager resources, HolderLookup.Provider registries, String name) {
        Identifier id = Identifier.tryParse(name);
        if (id != null && !templates.containsKey(id)) {
            prepare(resources, registries, id);
        }
    }

    private void prepare(ResourceManager resources, HolderLookup.Provider registries, Identifier id) {
        try (var input = resources.open(MapTemplateSerializer.getResourcePathFor(id))) {
            templates.put(id, MapTemplateSerializer.loadFrom(input, registries));
        } catch (IOException | RuntimeException error) {
            SemionTd.LOGGER.warn("Could not prepare Semion TD map {}.", id, error);
        }
    }

    MapTemplate lobby() throws ArenaLoadException {
        return get(LOBBY);
    }

    MapTemplate get(Identifier id) throws ArenaLoadException {
        var template = templates.get(id);
        if (template == null) {
            throw new ArenaLoadException("Map template " + id + " is unavailable. Check the data pack reload log.");
        }
        return template;
    }
}
