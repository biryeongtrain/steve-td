package kim.biryeong.semiontd.cosmetic;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.io.IOException;
import java.io.Reader;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import kim.biryeong.semiontd.SemionTd;
import kim.biryeong.semiontd.config.BundledBalanceDefaults;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.Equippable;

public final class CosmeticCatalog {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private final Path path;
    private final LinkedHashMap<String, Entry> entries = new LinkedHashMap<>();
    private boolean available;

    public CosmeticCatalog(Path path) {
        this.path = path;
    }

    public synchronized boolean load(RegistryAccess registryAccess) {
        if (path == null) {
            entries.clear();
            available = true;
            return true;
        }

        return install(registryAccess, read());
    }

    JsonObject read() {
        try {
            BundledBalanceDefaults.copyIfMissing("cosmetics.json", path);
            try (Reader reader = Files.newBufferedReader(path)) {
                return JsonParser.parseReader(reader).getAsJsonObject();
            }
        } catch (IOException | RuntimeException exception) {
            SemionTd.LOGGER.error("Failed to read cosmetic catalog {}.", path, exception);
            return null;
        }
    }

    boolean install(RegistryAccess registryAccess, JsonObject root) {
        if (root == null) {
            return false;
        }
        try {
            JsonArray serializedEntries = root.getAsJsonArray("entries");
            if (serializedEntries == null) {
                throw new IllegalArgumentException("Missing entries array.");
            }
            RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, registryAccess);
            LinkedHashMap<String, Entry> loadedEntries = new LinkedHashMap<>();
            for (JsonElement serializedEntry : serializedEntries) {
                JsonObject object = serializedEntry.getAsJsonObject();
                String id = object.get("id").getAsString();
                long price = object.get("price").getAsLong();
                EquipmentSlot slot = object.has("slot")
                        ? EquipmentSlot.byName(object.get("slot").getAsString())
                        : EquipmentSlot.HEAD;
                ItemStack item = ItemStack.CODEC.parse(ops, object.get("item"))
                        .getOrThrow(IllegalArgumentException::new);
                Entry entry = validatedEntry(id, price, slot, item);
                if (loadedEntries.putIfAbsent(entry.id(), entry) != null) {
                    throw new IllegalArgumentException("Duplicate cosmetic id: " + entry.id());
                }
            }
            entries.clear();
            entries.putAll(loadedEntries);
            available = true;
            return true;
        } catch (Exception exception) {
            SemionTd.LOGGER.error("Failed to load cosmetic catalog {}. Existing catalog state will remain unchanged.", path, exception);
            return false;
        }
    }

    public synchronized boolean available() {
        return available;
    }

    public synchronized List<Entry> entries() {
        return List.copyOf(entries.values());
    }

    public synchronized Optional<Entry> find(String id) {
        return Optional.ofNullable(entries.get(id));
    }

    public synchronized MutationResult add(RegistryAccess registryAccess, String id, long price, ItemStack item) {
        return add(registryAccess, id, price, EquipmentSlot.HEAD, item);
    }

    public synchronized MutationResult add(
            RegistryAccess registryAccess,
            String id,
            long price,
            EquipmentSlot slot,
            ItemStack item
    ) {
        if (!available) {
            return MutationResult.UNAVAILABLE;
        }
        if (entries.containsKey(id)) {
            return MutationResult.DUPLICATE;
        }
        Entry entry;
        try {
            entry = validatedEntry(id, price, slot, item);
        } catch (IllegalArgumentException exception) {
            return MutationResult.INVALID;
        }
        entries.put(entry.id(), entry);
        if (save(registryAccess)) {
            return MutationResult.SUCCESS;
        }
        entries.remove(entry.id());
        return MutationResult.SAVE_FAILED;
    }

    public synchronized MutationResult update(RegistryAccess registryAccess, String id, long price, ItemStack item) {
        if (!available) {
            return MutationResult.UNAVAILABLE;
        }
        Entry previous = entries.get(id);
        return previous == null
                ? MutationResult.MISSING
                : update(registryAccess, id, price, previous.slot(), item);
    }

    public synchronized MutationResult update(
            RegistryAccess registryAccess,
            String id,
            long price,
            EquipmentSlot slot,
            ItemStack item
    ) {
        if (!available) {
            return MutationResult.UNAVAILABLE;
        }
        Entry previous = entries.get(id);
        if (previous == null) {
            return MutationResult.MISSING;
        }
        Entry entry;
        try {
            entry = validatedEntry(id, price, slot, item);
        } catch (IllegalArgumentException exception) {
            return MutationResult.INVALID;
        }
        entries.put(id, entry);
        if (save(registryAccess)) {
            return MutationResult.SUCCESS;
        }
        entries.put(id, previous);
        return MutationResult.SAVE_FAILED;
    }

    public synchronized MutationResult remove(RegistryAccess registryAccess, String id) {
        if (!available) {
            return MutationResult.UNAVAILABLE;
        }
        LinkedHashMap<String, Entry> previousEntries = new LinkedHashMap<>(entries);
        Entry previous = entries.remove(id);
        if (previous == null) {
            return MutationResult.MISSING;
        }
        if (save(registryAccess)) {
            return MutationResult.SUCCESS;
        }
        entries.clear();
        entries.putAll(previousEntries);
        return MutationResult.SAVE_FAILED;
    }

    // Stage a mutation without changing the live shop or writing its file.
    CosmeticCatalog draft() {
        CosmeticCatalog next = new CosmeticCatalog(null);
        next.available = available;
        next.entries.putAll(entries);
        return next;
    }

    void install(CosmeticCatalog next) {
        entries.clear();
        entries.putAll(next.entries);
    }

    JsonObject encode(RegistryAccess registryAccess) {
        RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, registryAccess);
        JsonArray serializedEntries = new JsonArray();
        for (Entry entry : entries.values()) {
            JsonObject serializedEntry = new JsonObject();
            serializedEntry.addProperty("id", entry.id());
            serializedEntry.addProperty("price", entry.price());
            serializedEntry.addProperty("slot", entry.slot().getSerializedName());
            serializedEntry.add("item", ItemStack.CODEC.encodeStart(ops, entry.item())
                    .getOrThrow(IllegalArgumentException::new));
            serializedEntries.add(serializedEntry);
        }
        JsonObject root = new JsonObject();
        root.add("entries", serializedEntries);
        return root;
    }

    private boolean save(RegistryAccess registryAccess) {
        try {
            return path == null || write(encode(registryAccess));
        } catch (RuntimeException error) {
            SemionTd.LOGGER.error("Failed to encode cosmetic catalog {}.", path, error);
            return false;
        }
    }

    boolean write(JsonObject root) {
        if (path == null) {
            return true;
        }
        try {
            Path parent = path.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Path temporary = path.resolveSibling(path.getFileName() + ".tmp");
            Files.writeString(
                    temporary,
                    GSON.toJson(root) + System.lineSeparator(),
                    StandardOpenOption.CREATE,
                    StandardOpenOption.TRUNCATE_EXISTING,
                    StandardOpenOption.WRITE
            );
            try {
                Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING);
            }
            return true;
        } catch (IOException | RuntimeException exception) {
            SemionTd.LOGGER.error("Failed to save cosmetic catalog {}.", path, exception);
            return false;
        }
    }

    private static Entry validatedEntry(String id, long price, EquipmentSlot slot, ItemStack item) {
        if (id == null || id.isBlank() || price < 0 || !CosmeticItemSupport.supports(slot)
                || item == null || item.isEmpty()) {
            throw new IllegalArgumentException("Invalid cosmetic entry.");
        }
        Equippable equippable = item.get(DataComponents.EQUIPPABLE);
        if (equippable == null || equippable.slot() != slot) {
            throw new IllegalArgumentException("Cosmetic item must be equippable in its configured slot.");
        }
        return new Entry(id, price, slot, item.copyWithCount(1));
    }

    public record Entry(String id, long price, EquipmentSlot slot, ItemStack item) {
    }

    public enum MutationResult {
        SUCCESS,
        DUPLICATE,
        MISSING,
        INVALID,
        SAVE_FAILED,
        UNAVAILABLE
    }
}
