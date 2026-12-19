package com.videomap.client;

import com.videomap.FullFramePayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

/**
 * 客戶端入口：接收全彩畫面 payload。
 * 有裝 mod 的玩家只收全彩畫面（不再收 64 色地圖封包），
 * 由 FullColorCache 在背景執行緒取樣，主執行緒建立 MapItemSavedData
 * 並通知 MapTextureManager 重新上傳紋理（mixin 直接上傳 RGBA）。
 */
public class VideoMapClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        // payload type 的註冊在 common initializer (VideoMapNetwork.register)，
        // 這裡只註冊 receiver。
        ClientPlayNetworking.registerGlobalReceiver(FullFramePayload.TYPE,
                (payload, context) -> FullColorCache.onPayload(payload));

        ClientPlayConnectionEvents.DISCONNECT.register(
                (handler, client) -> FullColorCache.clear());
    }
}
