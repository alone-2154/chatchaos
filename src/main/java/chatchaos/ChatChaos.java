package chatchaos;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

public class ChatChaos implements ModInitializer {
    static class Config {
        String apiKey = "PUT_KEY_HERE";
        String video = "PUT_LIVE_LINK_HERE";
        int voteSeconds = 60;
        int pollSeconds = 10;
    }

    record Event(String name, Consumer<MinecraftServer> action) {}

    private final List<Event> events = new ArrayList<>();
    private final List<Event> options = new ArrayList<>();
    private Config config;
    private YouTubeChat chat;
    private int ticks;
    private int heartTicks;

    @Override
    public void onInitialize() {
        registerEvents();

        CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) ->
            dispatcher.register(Commands.literal("chaos")
                .then(Commands.literal("start").executes(ctx -> {
                    String error = start();
                    ctx.getSource().sendSystemMessage(Component.literal(error == null ? "الفوضى بدأت!" : error));
                    return 1;
                }))
                .then(Commands.literal("stop").executes(ctx -> {
                    stop(ctx.getSource().getServer());
                    ctx.getSource().sendSystemMessage(Component.literal("وقفنا"));
                    return 1;
                }))
                .then(Commands.literal("test")
                    .then(Commands.argument("number", IntegerArgumentType.integer(1, events.size())).executes(ctx -> {
                        run(ctx.getSource().getServer(), events.get(IntegerArgumentType.getInteger(ctx, "number") - 1));
                        return 1;
                    })))));

        ServerTickEvents.END_SERVER_TICK.register(this::tick);
        ServerLifecycleEvents.SERVER_STOPPING.register(this::stop);
    }

    private String start() {
        try {
            Path file = FabricLoader.getInstance().getConfigDir().resolve("chatchaos.json");
            Gson gson = new GsonBuilder().setPrettyPrinting().create();
            if (!Files.exists(file)) Files.writeString(file, gson.toJson(new Config()));
            config = gson.fromJson(Files.readString(file), Config.class);
        } catch (Exception e) {
            return "مشكلة في ملف الإعدادات config/chatchaos.json";
        }
        if (config.apiKey.startsWith("PUT") || config.video.startsWith("PUT")) {
            return "حط المفتاح ولينك البث في config/chatchaos.json";
        }
        if (chat != null) chat.stop();
        chat = new YouTubeChat(config.apiKey, config.video, config.pollSeconds);
        chat.start();
        newRound();
        return null;
    }

    private void stop(MinecraftServer server) {
        if (chat != null) chat.stop();
        chat = null;
        if (heartTicks > 0) restoreHealth(server);
    }

    private void newRound() {
        List<Event> shuffled = new ArrayList<>(events);
        Collections.shuffle(shuffled);
        options.clear();
        options.addAll(shuffled.subList(0, 3));
        chat.votes.clear();
        chat.votingOpen = true;
        ticks = Math.max(20, config.voteSeconds) * 20;
    }

    private void tick(MinecraftServer server) {
        if (heartTicks > 0 && --heartTicks == 0) restoreHealth(server);
        if (chat == null) return;

        if (--ticks <= 0) {
            int[] count = count();
            int best = Math.max(count[0], Math.max(count[1], count[2]));
            // Ties (and no votes) are settled at random among the leaders.
            List<Event> leaders = new ArrayList<>();
            for (int i = 0; i < 3; i++) if (count[i] == best) leaders.add(options.get(i));
            Collections.shuffle(leaders);
            run(server, leaders.get(0));
            newRound();
        } else if (ticks % 20 == 0) {
            int[] count = count();
            StringBuilder line = new StringBuilder("[" + ticks / 20 + "]");
            for (int i = 0; i < 3; i++) {
                line.append("  ").append(i + 1).append(") ").append(options.get(i).name())
                    .append(" : ").append(count[i]);
            }
            if (!chat.status.equals("متصل")) line.append("  | ").append(chat.status);
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                player.sendOverlayMessage(Component.literal(line.toString()));
            }
        }
    }

    private int[] count() {
        int[] count = new int[3];
        for (int vote : chat.votes.values()) count[vote - 1]++;
        return count;
    }

    private void run(MinecraftServer server, Event event) {
        command(server, "title @a title {\"text\":\"" + event.name() + "\",\"color\":\"red\"}");
        event.action().accept(server);
    }

    private static void command(MinecraftServer server, String command) {
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), command);
    }

    private void add(String name, String... commands) {
        events.add(new Event(name, server -> {
            for (String c : commands) command(server, c);
        }));
    }

    private void restoreHealth(MinecraftServer server) {
        heartTicks = 0;
        command(server, "execute as @a run attribute @s minecraft:max_health base set 20");
    }

    private void registerEvents() {
        add("كريبر ورا ضهرك", "execute at @a rotated ~ 0 run summon minecraft:creeper ^ ^ ^-4");
        add("العمالقة", "execute at @a run summon minecraft:zombie ~5 ~1 ~ {attributes:[{id:\"minecraft:scale\",base:4.0d}]}");
        events.add(new Event("قلب واحد 30 ثانية", server -> {
            command(server, "execute as @a run attribute @s minecraft:max_health base set 2");
            heartTicks = 30 * 20;
        }));
        events.add(new Event("خلط الإنفنتوري", server -> {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                Inventory inventory = player.getInventory();
                List<ItemStack> items = new ArrayList<>();
                for (int i = 0; i < 36; i++) items.add(inventory.getItem(i).copy());
                Collections.shuffle(items);
                for (int i = 0; i < 36; i++) inventory.setItem(i, items.get(i));
            }
        }));
        String diamond = "execute at @a run summon minecraft:item ~ ~8 ~ {Item:{id:\"minecraft:diamond\",count:1}}";
        add("مطر دايموند", diamond, diamond, diamond, diamond, diamond);
        add("TNT فوق دماغك", "execute at @a run summon minecraft:tnt ~ ~4 ~ {fuse:80}");
        add("العمى", "effect give @a minecraft:blindness 15");
        add("طيران في الهوا", "effect give @a minecraft:levitation 6 2");
        add("سرعة مجنونة", "effect give @a minecraft:speed 20 6");
    }
}
