package com.videomap.client;

import com.mojang.blaze3d.systems.RenderSystem;
import org.lwjgl.system.MemoryUtil;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;

/**
 * 跨版本（26.1 ～ 26.4.1）把 128x128 RGBA 上傳到 MapTextureManager$MapInstance 的紋理。
 *
 *  - 26.4+：MapInstance.textureResources (TextureResources) → texture() → GpuTexture
 *           → CommandEncoder.writeToTexture(GpuTexture, ByteBuffer, ...)
 *  - 26.1～26.3：MapInstance.texture (DynamicTexture) → getPixels() → NativeImage.getPointer()
 *           → 直接把 RGBA 複製到 NativeImage 記憶體 → texture.upload()
 *
 * 版本間不同的類別全部用 reflection 存取，同一份原始碼才能編譯所有版本。
 */
public final class MapTextureUploader {
    private static final int TILE = FullColorCache.TILE;
    private static final int RGBA_BYTES = FullColorCache.RGBA_BYTES;

    private static boolean resolved;

    // 26.4+
    private static Field textureResourcesField;
    private static Method textureResourcesTexture;
    private static Method writeToTexture;

    // 26.1 ～ 26.3
    private static Field dynamicTextureField;
    private static Method dynamicGetPixels;
    private static Method dynamicUpload;
    private static Method nativeGetPointer;

    private MapTextureUploader() {
    }

    /** 上傳成功回 true；失敗回 false（呼叫端 fallback 回 vanilla 64 色路徑）。 */
    public static boolean upload(Object mapInstance, ByteBuffer rgba) {
        try {
            if (!resolved) {
                resolve(mapInstance);
            }
            if (textureResourcesField != null) {
                Object resources = textureResourcesField.get(mapInstance);
                Object texture = textureResourcesTexture.invoke(resources);
                Object encoder = RenderSystem.getDevice().createCommandEncoder();
                writeToTexture.invoke(encoder, texture, rgba, 0, 0, 0, 0, TILE, TILE);
                return true;
            }
            if (dynamicTextureField != null) {
                Object texture = dynamicTextureField.get(mapInstance);
                Object image = dynamicGetPixels.invoke(texture);
                long dst = (Long) nativeGetPointer.invoke(image);
                long src = MemoryUtil.memAddress(rgba);
                MemoryUtil.memCopy(src, dst, RGBA_BYTES);
                dynamicUpload.invoke(texture);
                return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static synchronized void resolve(Object mapInstance) {
        if (resolved) {
            return;
        }
        Class<?> cls = mapInstance.getClass();

        // 26.4+：textureResources
        try {
            Field f = cls.getDeclaredField("textureResources");
            f.setAccessible(true);
            Method textureMethod = f.getType().getMethod("texture");
            Class<?> gpuTextureType = textureMethod.getReturnType();

            Object device = RenderSystem.getDevice();
            Class<?> encoderType = null;
            for (Method m : device.getClass().getMethods()) {
                if (m.getName().equals("createCommandEncoder") && m.getParameterCount() == 0) {
                    encoderType = m.getReturnType();
                    break;
                }
            }
            if (encoderType == null) {
                encoderType = RenderSystem.getDevice().createCommandEncoder().getClass();
            }
            Method write = encoderType.getMethod("writeToTexture", gpuTextureType, ByteBuffer.class,
                    int.class, int.class, int.class, int.class, int.class, int.class);
            write.setAccessible(true);

            textureResourcesField = f;
            textureResourcesTexture = textureMethod;
            writeToTexture = write;
            resolved = true;
            return;
        } catch (Throwable ignored) {
        }

        // 26.1 ～ 26.3：texture (DynamicTexture)
        try {
            Field f = cls.getDeclaredField("texture");
            f.setAccessible(true);
            Method getPixels = f.getType().getMethod("getPixels");
            Method upload = f.getType().getMethod("upload");
            Method getPointer = getPixels.getReturnType().getMethod("getPointer");

            dynamicTextureField = f;
            dynamicGetPixels = getPixels;
            dynamicUpload = upload;
            nativeGetPointer = getPointer;
        } catch (Throwable ignored) {
        }
        resolved = true;
    }
}
