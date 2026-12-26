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
        int cooldownSeconds = 3;
        int pollSeconds = 10;
    }

    record Event(String name, Consumer<MinecraftServer> action) {}

    private final List<Event> events = new ArrayList<>();
    private Config config;
    private YouTubeChat chat;
    private int ticks;
    /** command to run later -> ticks left */
    private final java.util.Map<String, Integer> later = new java.util.HashMap<>();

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
        ticks = 0;
        return null;
    }

    private void stop(MinecraftServer server) {
        if (chat != null) chat.stop();
        chat = null;
        later.keySet().forEach(cmd -> command(server, cmd));
        later.clear();
    }

    private void tick(MinecraftServer server) {
        for (var it = later.entrySet().iterator(); it.hasNext(); ) {
            var task = it.next();
            task.setValue(task.getValue() - 1);
            if (task.getValue() <= 0) {
                command(server, task.getKey());
                it.remove();
            }
        }
        if (chat == null) return;

        if (ticks > 0) ticks--;
        if (ticks == 0) {
            Integer number = chat.queue.poll();
            if (number != null && number <= events.size()) {
                run(server, events.get(number - 1));
                ticks = Math.max(1, config.cooldownSeconds) * 20;
            }
        }
        if (server.getTickCount() % 20 == 0) {
            String line = chat.status.equals("متصل") ? "تخريب: 1-15  |  مساعدة: 16-30" : chat.status;
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                player.sendOverlayMessage(Component.literal(line));
            }
        }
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

    private void timed(String name, String now, String undo, int seconds) {
        events.add(new Event(name, server -> {
            command(server, now);
            later.put(undo, seconds * 20);
        }));
    }

    private void random(String name, String format, String... choices) {
        events.add(new Event(name, server -> {
            List<String> list = new ArrayList<>(List.of(choices));
            Collections.shuffle(list);
            for (int i = 0; i < 3; i++) command(server, String.format(format, list.get(i)));
        }));
    }

    private void registerEvents() {
        String at = "execute at @a run ";
        // sabotage: 1..15
        add("زومبي عملاق", at + "summon minecraft:zombie ~5 ~1 ~ {attributes:[{id:\"minecraft:scale\",base:4.0d}]}");
        add("تفجيرات", at + "summon minecraft:tnt ~ ~4 ~ {fuse:60}",
                at + "summon minecraft:tnt ~2 ~5 ~ {fuse:70}", at + "summon minecraft:tnt ~-2 ~6 ~ {fuse:80}");
        add("طيران", "effect give @a minecraft:levitation 6 2");
        add("سكلتون بيسمم", at + "summon minecraft:bogged ~4 ~1 ~", at + "summon minecraft:bogged ~-4 ~1 ~");
        timed("نص قلب", "execute as @a run attribute @s minecraft:max_health base set 1",
                "execute as @a run attribute @s minecraft:max_health base set 20", 30);
        add("افكت الويذر", "effect give @a minecraft:wither 10 1");
        String arrow = at + "summon minecraft:arrow ~%s ~15 ~%s {Motion:[0.0d,-1.5d,0.0d]}";
        add("اسهم من السما", String.format(arrow, "", ""), String.format(arrow, "1", ""),
                String.format(arrow, "-1", ""), String.format(arrow, "", "1"), String.format(arrow, "", "-1"));
        add("زومبي صغير", at + "summon minecraft:zombie ~3 ~1 ~ {IsBaby:1b}");
        random("وحوش عشوائية", at + "summon minecraft:%s ~4 ~1 ~",
                "zombie", "skeleton", "creeper", "spider", "witch", "husk", "stray");
        add("وردن", at + "summon minecraft:warden ~6 ~1 ~");
        events.add(new Event("تحترق 10 ثواني", server -> {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) player.setRemainingFireTicks(200);
        }));
        add("جوع 10 ثواني", "effect give @a minecraft:hunger 10 100");
        add("حفرة لافا", at + "fill ~ ~-2 ~ ~ ~-1 ~ minecraft:air", at + "setblock ~ ~-3 ~ minecraft:lava");
        add("سندان فوقك", at + "setblock ~ ~10 ~ minecraft:anvil");
        add("ويذر بوس", at + "summon minecraft:wither ~ ~3 ~10");

        // help: 16..30
        add("تفاح ذهبي", "give @a minecraft:golden_apple 5");
        add("توتم", "give @a minecraft:totem_of_undying 1");
        add("قلوب زيادة", "effect give @a minecraft:health_boost 120 4",
                "effect give @a minecraft:instant_health 1 3");
        timed("كريتيف 15 ثانية", "gamemode creative @a", "gamemode survival @a[gamemode=creative]", 15);
        add("10 دايموند", "give @a minecraft:diamond 10");
        add("افكتات مساعدة", "effect give @a minecraft:strength 10 1", "effect give @a minecraft:speed 10 1",
                "effect give @a minecraft:regeneration 10 1", "effect give @a minecraft:resistance 10 1");
        add("5 ثواني بدون دمج", "effect give @a minecraft:resistance 5 4");
        random("بلوكات عشوائية", "give @a minecraft:%s 16",
                "cobblestone", "oak_log", "obsidian", "glass", "iron_block", "tnt", "sand");
        List<String> kills = new ArrayList<>();
        for (String mob : new String[]{"zombie", "skeleton", "creeper", "spider", "cave_spider", "husk",
                "stray", "drowned", "witch", "slime", "phantom", "bogged", "zombie_villager"}) {
            kills.add("kill @e[type=minecraft:" + mob + "]");
        }
        add("الوحوش العادية تموت", kills.toArray(new String[0]));
        add("15 اندر بيرل", "give @a minecraft:ender_pearl 15");
        String end = "execute in minecraft:the_end run ";
        add("نروح الاند", end + "forceload add 100 0", end + "fill 98 49 -2 102 49 2 minecraft:obsidian",
                end + "fill 98 50 -2 102 52 2 minecraft:air", end + "tp @a 100 50 0", end + "forceload remove 100 0");
        add("قروي بيبيع ادوات قوية", at + "summon minecraft:villager ~2 ~ ~ {VillagerData:{profession:\"minecraft:weaponsmith\",level:5,type:\"minecraft:plains\"},Offers:{Recipes:["
                + trade("diamond_sword", "sharpness", 5) + "," + trade("diamond_pickaxe", "efficiency", 5) + "]}}",
                "give @a minecraft:emerald 10");
        add("10 نذرايت", "give @a minecraft:netherite_ingot 10");
        add("قتل الويذر بوس", "kill @e[type=minecraft:wither]");
        add("جولم", at + "summon minecraft:iron_golem ~2 ~1 ~");
    }

    private static String trade(String item, String enchant, int level) {
        return "{buy:{id:\"minecraft:emerald\",count:5},sell:{id:\"minecraft:" + item
                + "\",count:1,components:{\"minecraft:enchantments\":{\"minecraft:" + enchant + "\":" + level
                + "}}},maxUses:3}";
    }
}
