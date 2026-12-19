package com.videomap;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionLevel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

public class VideoMapMod implements ModInitializer {
    public static final Logger LOGGER = LoggerFactory.getLogger("videomap");

    @Override
    public void onInitialize() {
        ModConfig.load();

        CommandRegistrationCallback.EVENT.register(this::registerCommands);
        ServerTickEvents.END_SERVER_TICK.register(ScreenManager::tick);
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> ScreenManager.stopAll());
        ServerPlayConnectionEvents.DISCONNECT.register(
                (handler, server) -> ScreenManager.stop(handler.player.getUUID()));

        LOGGER.info("VideoMap ready - use /VMap <filename>");
    }

    private void registerCommands(CommandDispatcher<CommandSourceStack> dispatcher,
                                  CommandBuildContext registryAccess,
                                  Commands.CommandSelection environment) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("VMap");
        if (!ModConfig.get().allowAllPlayers) {
            root = root.requires(PermissionPredicates.require(
                    Identifier.fromNamespaceAndPath("videomap", "use"),
                    PermissionLevel.GAMEMASTERS));
        }

        dispatcher.register(root
                .then(Commands.literal("stop").executes(ctx -> {
                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                    ctx.getSource().sendSuccess(
                            () -> Component.literal(ScreenManager.stop(player.getUUID())), false);
                    return 1;
                }))
                .then(Commands.literal("clean").executes(ctx -> {
                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                    ctx.getSource().sendSuccess(
                            () -> Component.literal(ScreenManager.clean(player)), false);
                    return 1;
                }))
                .then(Commands.literal("list").executes(ctx -> {
                    ctx.getSource().sendSuccess(
                            () -> Component.literal(listFiles()), false);
                    return 1;
                }))
                .then(Commands.literal("reload").executes(ctx -> {
                    ScreenManager.stopAll();
                    ModConfig.load();
                    ctx.getSource().sendSuccess(
                            () -> Component.literal("設定檔已重新載入"), false);
                    return 1;
                }))
                .then(Commands.argument("filename", StringArgument.string())
                        .executes(ctx -> {
                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                            String name = StringArgument.getString(ctx, "filename");
                            ctx.getSource().sendSuccess(
                                    () -> Component.literal(ScreenManager.start(player, name)),
                                    false);
                            return 1;
                        })));
    }

    private static String listFiles() {
        File dir = new File("VideoMap");
        File[] files = dir.listFiles();
        if (files == null || files.length == 0) {
            return "VideoMap 資料夾是空的";
        }
        List<String> names = new ArrayList<>();
        for (File f : files) {
            String n = f.getName();
            if (f.isDirectory() || isSupported(n)) {
                names.add(f.isDirectory() ? n + "/" : n);
            }
        }
        if (names.isEmpty()) {
            return "沒有可用的影片或圖片";
        }
        names.sort(null);
        return "可用檔案: " + String.join(", ", names);
    }

    private static boolean isSupported(String name) {
        String lower = name.toLowerCase();
        return lower.endsWith(".mp4") || lower.endsWith(".mov")
                || lower.endsWith(".m2ts") || lower.endsWith(".ts")
                || lower.endsWith(".webm") || lower.endsWith(".mkv")
                || lower.endsWith(".avi") || lower.endsWith(".gif")
                || lower.endsWith(".png") || lower.endsWith(".jpg")
                || lower.endsWith(".jpeg") || lower.endsWith(".bmp");
    }
}
