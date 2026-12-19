package com.videomap;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/** Keeps one map-wall session per player and advances them on server ticks. */
public final class ScreenManager {
    private static final Map<UUID, ScreenSession> sessions = new HashMap<>();
    private static long tickCounter;

    private ScreenManager() {
    }

    public static synchronized String start(ServerPlayer player, String name) {
        ModConfig cfg = ModConfig.get();
        VideoSource source = VideoSource.resolve(name);
        if (source == null) {
            return "找不到檔案: " + name + "（放在 VideoMap 資料夾）";
        }

        stop(player.getUUID());
        if (sessions.size() >= cfg.maxScreens && !sessions.isEmpty()) {
            UUID oldest = sessions.keySet().iterator().next();
            stop(oldest);
        }

        try {
            ScreenSession session = new ScreenSession(player, source, cfg);
            sessions.put(player.getUUID(), session);
            return String.format("已在正前方架設 %dx%d 地圖牆 (3840x2160)，播放 %s",
                    cfg.columns, cfg.rows, name);
        } catch (Exception e) {
            VideoMapMod.LOGGER.error("Failed to start /VMap {}", name, e);
            return "無法播放: " + e.getMessage()
                    + "（請確認 ffmpeg 可用，且檔案是支援的格式）";
        }
    }

    public static synchronized String stop(UUID uuid) {
        ScreenSession session = sessions.remove(uuid);
        if (session == null) {
            return "目前沒有正在播放的畫面";
        }
        session.stop();
        return "已停止並還原畫面";
    }

    /** Removes leftover map frames from earlier sessions around the player. */
    public static synchronized String clean(ServerPlayer player) {
        AABB box = new AABB(
                player.getX() - 128, player.getY() - 128, player.getZ() - 128,
                player.getX() + 128, player.getY() + 128, player.getZ() + 128);
        int removed = 0;
        for (Entity entity : player.level().getEntities(player, box,
                e -> e instanceof ItemFrame)) {
            ItemFrame frame = (ItemFrame) entity;
            if (frame.getItem().is(Items.FILLED_MAP)) {
                frame.discard();
                removed++;
            }
        }
        return "已清除 " + removed + " 個殘留的地圖展示框";
    }

    public static synchronized void stopAll() {
        for (ScreenSession session : sessions.values()) {
            session.stop();
        }
        sessions.clear();
    }

    public static synchronized void tick(MinecraftServer server) {
        if (sessions.isEmpty()) {
            return;
        }
        tickCounter++;
        int ticksPerFrame = Math.max(1, 20 / Math.max(1, ModConfig.get().fps));
        Iterator<Map.Entry<UUID, ScreenSession>> it = sessions.entrySet().iterator();
        while (it.hasNext()) {
            ScreenSession session = it.next().getValue();
            if (tickCounter % ticksPerFrame == 0) {
                session.applyNextFrame();
            }
            if (session.isClosed()) {
                it.remove();
            }
        }
    }
}
