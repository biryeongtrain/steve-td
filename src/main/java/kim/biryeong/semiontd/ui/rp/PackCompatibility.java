package kim.biryeong.semiontd.ui.rp;

import com.google.gson.JsonObject;
import eu.pb4.polymer.resourcepack.api.PackResource;
import com.google.gson.JsonParser;
import eu.pb4.polymer.resourcepack.api.ResourcePackBuilder;
import java.util.List;

public final class PackCompatibility {
    private PackCompatibility() {}

    public static void apply(ResourcePackBuilder builder) {
        supplyDefaults(builder);
        builder.addResourceConverter(PackCompatibility::convert);
    }

    static PackResource convert(String path, PackResource original) {
        return switch (path) {
            case "assets/polyfactory/textures/sgui/elements/generic_bar_background (kopia).png" -> null;
            case "assets/minecraft/atlases/blocks.json", "assets/minecraft/atlases/items.json" ->
                    guiAtlas(original, path.endsWith("/items.json"));
            case "assets/polyfactory/models/block/gated_cable.json", "assets/polyfactory/models/block/gated_cable_on.json" ->
                    particle(original, "side");
            case "assets/polyfactory/models/block/sawmill_saw.json", "assets/polyfactory/models/block/sawmill_saw_active.json" ->
                    particle(original, "saw");
            case "assets/dynamo/models/item/wheels.json" -> particle(original, "0");
            case "assets/polyfactory/models/block/fluid/canister_model.json" -> {
                JsonObject model = original.asJson().getAsJsonObject();
                // The fluid mesh has its own geometry. PolyFactory 0.13.3 ships only inner/outer item models.
                if (model.has("elements") && model.has("parent") && "polyfactory:item/canister".equals(model.get("parent").getAsString())) {
                    model.remove("parent");
                    yield PackResource.fromJson(model);
                }
                yield original;
            }
            default -> original;
        };
    }

    private static PackResource particle(PackResource original, String key) {
        JsonObject model = original.asJson().getAsJsonObject();
        JsonObject textures = model.getAsJsonObject("textures");
        if (textures == null || !textures.has(key)) return original;
        if (textures.has("particle") && !"polyfactory:block/cable/cable_gate_side".equals(textures.get("particle").getAsString())) {
            return original;
        }
        textures.addProperty("particle", "#" + key);
        return PackResource.fromJson(model);
    }

    // GUI sprites belong to the items atlas in 26.3. Preserve all other sources and their order.
    private static PackResource guiAtlas(PackResource original, boolean items) {
        JsonObject atlas = original.asJson().getAsJsonObject();
        if (!atlas.has("sources")) return original;
        boolean keep = items;
        boolean changed = false;
        var iterator = atlas.getAsJsonArray("sources").iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            if (!entry.isJsonObject()) continue;
            var source = entry.getAsJsonObject();
            if (!source.has("source") || !"sgui/elements".equals(source.get("source").getAsString())
                    || !source.has("prefix") || !"sgui/elements/".equals(source.get("prefix").getAsString())) continue;
            if (keep) {
                keep = false;
            } else {
                iterator.remove();
                changed = true;
            }
        }
        return changed ? PackResource.fromJson(atlas) : original;
    }

    // 26.3 resolves the template itself as well as children that override #all for each crack stage.
    private static void supplyDefaults(ResourcePackBuilder builder) {
        for (String name : List.of("penguin_egg_template", "template_crab_egg", "template_two_crab_eggs", "template_three_crab_eggs")) {
            String path = "assets/friendsandfoes/models/block/" + name + ".json";
            String model = builder.getStringDataOrSource(path);
            if (model == null) continue;
            JsonObject root = JsonParser.parseString(model).getAsJsonObject();
            JsonObject textures = root.getAsJsonObject("textures");
            if (textures == null || textures.has("all")) continue;
            JsonObject all = new JsonObject();
            all.addProperty("sprite", name.startsWith("penguin") ? "friendsandfoes:block/penguin_egg" : "friendsandfoes:block/crab_egg");
            textures.add("all", all);
            builder.addStringData(path, root.toString());
        }
    }
}
