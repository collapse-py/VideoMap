package com.videomap;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;

/** 全彩畫面 payload 的註冊與傳送（server 端）。 */
public final class VideoMapNetwork {
    /** 允許的最大封包大小：4K RGB 再多一點（實際傳 960x540 = 1.5MB）。 */
    public static final int MAX_FRAME_BYTES = 3840 * 2160 * 3 + 1024;

    private VideoMapNetwork() {
    }

    /** 在 common initializer 呼叫（client/server 都會執行）。 */
    public static void register() {
        PayloadTypeRegistry.clientboundPlay().registerLarge(
                FullFramePayload.TYPE, FullFramePayload.CODEC, MAX_FRAME_BYTES);
    }

    /** 只有裝了 VideoMap 客戶端的玩家才回 true（避免傳給 vanilla 客戶端）。 */
    public static boolean canSendFullColor(ServerPlayer player) {
        try {
            return ServerPlayNetworking.canSend(player, FullFramePayload.TYPE);
        } catch (Exception e) {
            return false;
        }
    }

    public static void sendFullFrame(ServerPlayer player, FullFramePayload payload) {
        try {
            ServerPlayNetworking.send(player, payload);
        } catch (Exception ignored) {
        }
    }
}
