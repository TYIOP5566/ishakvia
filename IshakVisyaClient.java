package com.example.visualmod;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class VisualModClient implements ClientModInitializer {

    public static String activeProfileName = "default";
    public static ProfileData activeProfile = new ProfileData();

    private static KeyBinding toggleHudKey;
    private static final Map<String, KeyBinding> ACTION_KEYS = new LinkedHashMap<>();

    @id86240433 (@Override)
    public void onInitializeClient() {
        try {
            activeProfile = ConfigManager.loadProfile(activeProfileName);
            HudManager.enabled = activeProfile.dynamicIsland;
            HudManager.snapToGrid = activeProfile.snapToGrid;
            HudManager.gridSize = Math.max(1, activeProfile.gridSize);
            HudManager.importWidgets(activeProfile.hudWidgets);

            toggleHudKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                    "key.ishakvisya.toggle_hud",
                    InputUtil.Type.KEYSYM,
                    GLFW.GLFW_KEY_H,
                    "category.ishakvisya"
            ));

            for (Map.Entry<String, Integer> entry : activeProfile.funtimeKeybinds.entrySet()) {
                String actionKey = entry.getKey();
                int code = entry.getValue() != null ? entry.getValue() : GLFW.GLFW_KEY_UNKNOWN;
                KeyBinding kb = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                        "key.ishakvisya." + actionKey,
                        InputUtil.Type.KEYSYM,
                        code,
                        "category.ishakvisya.funtime"
                ));
                ACTION_KEYS.put(actionKey, kb);
            }

            HudRenderCallback.EVENT.register(VisualModClient::renderHud);

            ClientTickEvents.END_CLIENT_TICK.register(client -> {
                if (client == null) return;

                if (toggleHudKey != null) {
                    while (toggleHudKey.wasPressed()) {
                        activeProfile.showHud = !activeProfile.showHud;
                        saveCurrentProfile();
                    }
                }

                for (Map.Entry<String, KeyBinding> e : ACTION_KEYS.entrySet()) {
                    KeyBinding kb = e.getValue();
                    if (kb != null) {
                        while (kb.wasPressed()) {
                            FunTimeSwapModule.triggerKeyAction(e.getKey());
                        }
                    }
                }

                HudManager.tickChatDrag(client);
            });
        } catch (Exception ex) {
            System.err.println("[ishakVisya] Ошибка инициализации клиента: " + ex.getMessage());
        }
    }

    public static void saveCurrentProfile() {
        activeProfile.dynamicIsland = HudManager.enabled;
        activeProfile.snapToGrid = HudManager.snapToGrid;


activeProfile.gridSize = HudManager.gridSize;
        activeProfile.hudWidgets = HudManager.exportWidgets();
        ConfigManager.saveProfile(activeProfileName, activeProfile);
    }

    private static void renderHud(DrawContext context, RenderTickCounter tickCounter) {
        if (!activeProfile.showHud) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.player == null || mc.world == null || mc.options.hudHidden) return;

        HudManager.renderDynamicIsland(context, FunTimeSwapModule.getLastActionStatus());
        HudManager.renderEditHint(context);
    }

    public static final class ProfileData {
        public boolean showHud = true;
        public boolean dynamicIsland = true;
        public boolean snapToGrid = true;
        public int gridSize = 4;
        public Map<String, Integer> funtimeKeybinds = new LinkedHashMap<>();
        public Map<String, HudManager.WidgetPos> hudWidgets = new LinkedHashMap<>();

        public ProfileData() {
            funtimeKeybinds.put("elytra_swap", GLFW.GLFW_KEY_R);
            funtimeKeybinds.put("totem_swap", GLFW.GLFW_KEY_F);
            funtimeKeybinds.put("trident_boost", GLFW.GLFW_KEY_V);
            funtimeKeybinds.put("chorus_fruit", GLFW.GLFW_KEY_C);
            funtimeKeybinds.put("ender_pearl", GLFW.GLFW_KEY_X);
            funtimeKeybinds.put("god_apple", GLFW.GLFW_KEY_G);
            funtimeKeybinds.put("firework_rocket", GLFW.GLFW_KEY_J);
        }
    }

    public static final class ConfigManager {
        private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
        private static final Path CONFIG_DIR = resolveConfigDir();

        private ConfigManager() {}

        private static Path resolveConfigDir() {
            try {
                Class<?> loaderClass = Class.forName("net.fabricmc.loader.api.FabricLoader");
                Object instance = loaderClass.getMethod("getInstance").invoke(null);
                Path gameConfigDir = (Path) loaderClass.getMethod("getConfigDir").invoke(instance);
                return gameConfigDir.resolve("ishakvisya").resolve("configs");
            } catch (Exception ignored) {
                return Paths.get("config", "ishakvisya", "configs");
            }
        }

        public static void ensureDir() {
            try {
                Files.createDirectories(CONFIG_DIR);
            } catch (IOException ignored) {
            }
        }

        public static List<String> listProfiles() {
            ensureDir();
            try (Stream<Path> stream = Files.list(CONFIG_DIR)) {
                return stream
                        .filter(Files::isRegularFile)
                        .map(p -> p.getFileName().toString())
                        .filter(name -> name.endsWith(".json"))
                        .map(name -> name.substring(0, name.length() - 5))
                        .sorted()
                        .collect(Collectors.toList());
            } catch (IOException e) {
                return Collections.emptyList();
            }
        }

        public static boolean saveProfile(String name, ProfileData data) {
            ensureDir();
            String safe = sanitizeName(name);
            if (safe.isEmpty() || data == null) return false;
            Path target = CONFIG_DIR.resolve(safe + ".json");
            try {
                Files.writeString(target, GSON.toJson(data), StandardCharsets.UTF_8);
                return true;
            } catch (IOException e) {
                return false;
            }
        }

        public static ProfileData loadProfile(String name) {
            ensureDir();
            String safe = sanitizeName(name);
            if (safe.isEmpty()) safe = "default";
            Path target = CONFIG_DIR.resolve(safe + ".json");
            if (!Files.exists(target)) {
                ProfileData def = new ProfileData();
                saveProfile(safe, def);
                return def;
            }
            try {
                String json = Files.readString(target,


StandardCharsets.UTF_8);
                ProfileData loaded = GSON.fromJson(json, ProfileData.class);
                if (loaded == null) return new ProfileData();
                if (loaded.funtimeKeybinds == null) loaded.funtimeKeybinds = new ProfileData().funtimeKeybinds;
                if (loaded.hudWidgets == null) loaded.hudWidgets = new LinkedHashMap<>();
                return loaded;
            } catch (Exception e) {
                return new ProfileData();
            }
        }

        private static String sanitizeName(String name) {
            if (name == null) return "";
            return name.trim().replaceAll("[^a-zA-Z0-9_-]", "_");
        }
    }

    public static final class FunTimeSwapModule {
        private static final Map<String, Long> COOLDOWNS = new LinkedHashMap<>();
        private static final long COOLDOWN_MS = 350L;

        public static final Map<String, Item> FUNTIME_ITEMS;

        static {
            Map<String, Item> map = new LinkedHashMap<>();
            map.put("elytra_swap", Items.ELYTRA);
            map.put("totem_swap", Items.TOTEM_OF_UNDYING);
            map.put("trident_boost", Items.TRIDENT);
            map.put("chorus_fruit", Items.CHORUS_FRUIT);
            map.put("ender_pearl", Items.ENDER_PEARL);
            map.put("god_apple", Items.ENCHANTED_GOLDEN_APPLE);
            map.put("firework_rocket", Items.FIREWORK_ROCKET);
            FUNTIME_ITEMS = Collections.unmodifiableMap(map);
        }

        private FunTimeSwapModule() {}

        public static String getLastActionStatus() {
            long now = System.currentTimeMillis();
            for (Map.Entry<String, Long> e : COOLDOWNS.entrySet()) {
                if (now - e.getValue() < COOLDOWN_MS) {
                    return "SWAP:" + e.getKey().toUpperCase(Locale.ROOT);
                }
            }
            return "READY";
        }

        public static void triggerKeyAction(String actionKey) {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc == null || mc.player == null || mc.world == null) return;

            long now = System.currentTimeMillis();
            Long last = COOLDOWNS.get(actionKey);
            if (last != null && now - last < COOLDOWN_MS) return;
            COOLDOWNS.put(actionKey, now);

            Item targetItem = FUNTIME_ITEMS.get(actionKey);
            if (targetItem == null) return;

            PlayerInventory inv = mc.player.getInventory();
            int slot = findHotbarSlot(inv, targetItem);
            if (slot >= 0) {
                inv.setSelectedSlot(slot);
                mc.player.sendMessage(
                        Text.literal("§b[ishakVisya] §fСлот §e" + (slot + 1) + " §7(" + actionKey + ")"),
                        true
                );
            } else {
                mc.player.sendMessage(
                        Text.literal("§c[ishakVisya] §7Нет в хотбаре: §f" + actionKey),
                        true
                );
            }
        }

        private static int findHotbarSlot(PlayerInventory inv, Item item) {
            for (int i = 0; i < 9; i++) {
                ItemStack stack = inv.getStack(i);
                if (!stack.isEmpty() && stack.getItem() == item) {
                    return i;
                }
            }
            return -1;
        }
    }

    public static final class HudManager {
        public static boolean enabled = true;
        public static boolean snapToGrid = true;
        public static int gridSize = 4;

        public static final class WidgetPos {
            public int x;
            public int y;
            public int width;
            public int height;

            public WidgetPos() {}

            public WidgetPos(int x, int y, int width, int height) {
                this.x = x;
                this.y = y;
                this.width = width;
                this.height = height;
            }
        }

        private static final Map<String, WidgetPos> WIDGETS = new LinkedHashMap<>();
        private static String draggingId = null;


private static int dragOffsetX = 0;
        private static int dragOffsetY = 0;
        private static boolean prevMouseDown = false;

        private HudManager() {}

        public static Map<String, WidgetPos> exportWidgets() {
            Map<String, WidgetPos> copy = new LinkedHashMap<>();
            for (Map.Entry<String, WidgetPos> e : WIDGETS.entrySet()) {
                WidgetPos p = e.getValue();
                copy.put(e.getKey(), new WidgetPos(p.x, p.y, p.width, p.height));
            }
            return copy;
        }

        public static void importWidgets(Map<String, WidgetPos> loaded) {
            WIDGETS.clear();
            if (loaded == null) return;
            for (Map.Entry<String, WidgetPos> e : loaded.entrySet()) {
                if (e.getValue() != null) {
                    WidgetPos p = e.getValue();
                    WIDGETS.put(e.getKey(), new WidgetPos(p.x, p.y, Math.max(40, p.width), Math.max(14, p.height)));
                }
            }
        }

        public static boolean isChatEditActive() {
            MinecraftClient mc = MinecraftClient.getInstance();
            return enabled && mc != null && mc.currentScreen instanceof ChatScreen;
        }

        public static WidgetPos getOrCreate(String id, int defaultX, int defaultY, int width, int height) {
            return WIDGETS.computeIfAbsent(id, k -> new WidgetPos(defaultX, defaultY, width, height));
        }

        public static void tickChatDrag(MinecraftClient mc) {
            if (!isChatEditActive() || mc == null || mc.getWindow() == null) {
                draggingId = null;
                prevMouseDown = false;
                return;
            }

            long handle = mc.getWindow().getHandle();
            boolean mouseDown = GLFW.glfwGetMouseButton(handle, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;

            double[] cx = new double[1];
            double[] cy = new double[1];
            GLFW.glfwGetCursorPos(handle, cx, cy);

            double scale = mc.getWindow().getScaleFactor();
            double mouseX = cx[0] / scale;
            double mouseY = cy[0] / scale;
            int sw = mc.getWindow().getScaledWidth();
            int sh = mc.getWindow().getScaledHeight();

            if (mouseDown && !prevMouseDown) {
                for (Map.Entry<String, WidgetPos> entry : WIDGETS.entrySet()) {
                    WidgetPos p = entry.getValue();
                    if (mouseX >= p.x && mouseX <= p.x + p.width && mouseY >= p.y && mouseY <= p.y + p.height) {
                        draggingId = entry.getKey();
                        dragOffsetX = (int) Math.round(mouseX - p.x);
                        dragOffsetY = (int) Math.round(mouseY - p.y);
                        break;
                    }
                }
            } else if (mouseDown && draggingId != null) {
                WidgetPos p = WIDGETS.get(draggingId);
                if (p != null) {
                    int nx = (int) Math.round(mouseX - dragOffsetX);
                    int ny = (int) Math.round(mouseY - dragOffsetY);
                    if (snapToGrid && gridSize > 1) {
                        nx = Math.round(nx / (float) gridSize) * gridSize;
                        ny = Math.round(ny / (float) gridSize) * gridSize;
                    }
                    p.x = Math.max(2, Math.min(Math.max(2, sw - p.width - 2), nx));
                    p.y = Math.max(2, Math.min(Math.max(2, sh - p.height - 2), ny));
                }
            } else if (!mouseDown && prevMouseDown) {
                if (draggingId != null) {
                    draggingId = null;
                    saveCurrentProfile();
                }
            }

            prevMouseDown = mouseDown;
        }

        public static void renderDynamicIsland(DrawContext context, String statusTag) {
            if (!enabled) return;
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc == null || mc.player == null || mc.world == null || mc.options.hudHidden) return;

            int sw =


context.getScaledWindowWidth();
            int sh = context.getScaledWindowHeight();
            TextRenderer tr = mc.textRenderer;

            String nick = (mc.getSession() != null && mc.getSession().getUsername() != null)
                    ? mc.getSession().getUsername() : "Player";
            int fps = mc.getCurrentFps();

            int pingMs = 0;
            if (mc.getNetworkHandler() != null) {
                PlayerListEntry entry = mc.getNetworkHandler().getPlayerListEntry(mc.player.getUuid());
                if (entry != null) pingMs = Math.max(0, entry.getLatency());
            }

            String content = String.format(
                    Locale.ROOT,
                    "%s · %d FPS · %dms · %d %d %d · %s",
                    nick, fps, pingMs,
                    mc.player.getBlockX(), mc.player.getBlockY(), mc.player.getBlockZ(),
                    statusTag == null ? "OK" : statusTag
            );

            int maxWidth = Math.max(60, sw - 4);
            int width = Math.min(maxWidth, Math.max(180, tr.getWidth(content) + 28));
            int height = 22;
            WidgetPos pos = getOrCreate("dynamic_island", sw / 2 - width / 2, 8, width, height);
            pos.width = width;
            pos.height = height;
            pos.x = Math.max(2, Math.min(Math.max(2, sw - width - 2), pos.x));
            pos.y = Math.max(2, Math.min(Math.max(2, sh - height - 2), pos.y));

            int bg = 0xE60B0D14;
            context.fill(pos.x + 2, pos.y, pos.x + width - 2, pos.y + height, bg);
            context.fill(pos.x, pos.y + 2, pos.x + width, pos.y + height - 2, bg);
            context.fill(pos.x + 8, pos.y + 8, pos.x + 14, pos.y + 14, 0xFF34D399);
            context.drawTextWithShadow(tr, content, pos.x + 20, pos.y + 7, 0xFFFFFFFF);

            if (isChatEditActive()) {
                int outline = "dynamic_island".equals(draggingId) ? 0xFFFBBF24 : 0xFF38BDF8;
                context.fill(pos.x, pos.y, pos.x + width, pos.y + 1, outline);
                context.fill(pos.x, pos.y + height - 1, pos.x + width, pos.y + height, outline);
                context.fill(pos.x, pos.y, pos.x + 1, pos.y + height, outline);
                context.fill(pos.x + width - 1, pos.y, pos.x + width, pos.y + height, outline);
            }
        }

        public static void renderEditHint(DrawContext context) {
            if (!isChatEditActive()) return;
            MinecraftClient mc = MinecraftClient.getInstance();
            String hint = "HUD EDIT: тяни островок мышью (сохраняется в профиль)";
            int sw = context.getScaledWindowWidth();
            int w = mc.textRenderer.getWidth(hint) + 12;
            int x = sw / 2 - w / 2;
            int y = 36;
            context.fill(x, y, x + w, y + 16, 0xB80F172A);
            context.drawTextWithShadow(mc.textRenderer, hint, x + 6, y + 4, 0xFF38BDF8);
        }
    }
}