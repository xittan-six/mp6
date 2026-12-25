package co.goop.mediaplayer;

import co.goop.mediaplayer.ui.Setting;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

import java.util.LinkedHashMap;
import java.util.Map;

/** The mod's keys, as ordinary Minecraft ones: they show under Controls as well as in the menu here. */
public final class Keys {
    private Keys() { }

    private static final KeyMapping.Category CATEGORY =
            KeyMapping.Category.register(Identifier.fromNamespaceAndPath("mediaplayer", "main"));
    private static final Map<String, KeyMapping> KEYS = new LinkedHashMap<>();
    private static final Map<String, Runnable> RUN = new LinkedHashMap<>();

    static void init() {
        add("menu", InputConstants.KEY_M, MediaPlayerMod::openMenu);
        for (Setting s : Config.all())
            if (s instanceof Setting.KeyAction k) add(k.id(), InputConstants.UNKNOWN.getValue(), k.run());
    }

    private static void add(String id, int key, Runnable run) {
        KEYS.put(id, KeyMappingHelper.registerKeyMapping(
                new KeyMapping("key.mediaplayer." + id, InputConstants.Type.KEYBOARD, key, CATEGORY)));
        RUN.put(id, run);
    }

    static void tick() {
        KEYS.forEach((id, key) -> { while (key.consumeClick()) RUN.get(id).run(); });
    }

    public static String name(String id) {
        KeyMapping key = KEYS.get(id);
        return key.isUnbound() ? "No key" : key.getTranslatedKeyMessage().getString();
    }

    public static void bind(String id, InputConstants.Key key) {
        KEYS.get(id).setKey(key);
        KeyMapping.resetMapping();
        Minecraft.getInstance().options.save();
    }
}