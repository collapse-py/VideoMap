package com.videomap.client.mixin;

import com.videomap.client.FullColorCache;
import com.videomap.client.MapTextureUploader;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.nio.ByteBuffer;

/**
 * 客戶端全彩地圖渲染：在 MapTextureManager.MapInstance.updateTextureIfNeeded()
 * 開頭攔截，若這張地圖有全彩 RGBA 資料，就直接把 direct ByteBuffer 上傳到 texture
 * 並取消原方法（不配置 NativeImage、不跑 128x128 setPixel）。
 * 若沒有全彩資料（例如 vanilla 伺服器），不取消 → 走原本 64 色路徑。
 */
@Mixin(targets = "net.minecraft.client.resources.MapTextureManager$MapInstance")
public abstract class MapTextureManagerMixin {
    @Shadow
    @Final
    private Identifier location;

    @Shadow
    private boolean requiresUpload;

    @Inject(method = "updateTextureIfNeeded", at = @At("HEAD"), cancellable = true)
    private void videomap$applyFullColor(CallbackInfo ci) {
        if (!this.requiresUpload) {
            return;
        }
        String path = this.location.getPath();
        if (!path.startsWith("map/")) {
            return;
        }
        int mapId;
        try {
            mapId = Integer.parseInt(path.substring(4));
        } catch (NumberFormatException e) {
            return;
        }
        ByteBuffer rgba = FullColorCache.getTileRgba(mapId);
        if (rgba == null) {
            return; // 沒有全彩資料 → vanilla 64 色渲染
        }
        if (!MapTextureUploader.upload(this, rgba)) {
            return;
        }
        this.requiresUpload = false;
        ci.cancel();
    }
}
