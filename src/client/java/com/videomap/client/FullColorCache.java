package com.videomap.client;

import com.videomap.FullFramePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.MapTextureManager;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 客戶端全彩快取。
 *
 * 效能設計：
 *  - 取樣（960x540 RGB -> 510 張 128x128 RGBA）在單一背景執行緒做，不卡 render thread。
 *  - 每張地圖的 RGBA 直接寫入 direct ByteBuffer（雙緩衝 front/back），
 *    mixin 用 writeToTexture 直接上傳，不配置 NativeImage、不跑 16K 次 setPixel。
 *  - 只處理「來源區域有變化」的地圖；未變化的地圖直接沿用 front 的像素。
 *  - 主執行緒只對有變化的地圖呼叫 MapTextureManager.update()。
 *  - payload 以「最新一幀」slot 傳遞，worker 跟不上時自動丟掉中間幀。
 */
public final class FullColorCache {
    public static final int TILE = 128;
    public static final int RGBA_BYTES = TILE * TILE * 4;

    private static final Logger LOGGER = LoggerFactory.getLogger("videomap");

    private static final Object LOCK = new Object();
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "videomap-sampler");
        t.setDaemon(true);
        return t;
    });

    // ---- 主執行緒（render thread）狀態 ----
    private static Buffers front;
    private static int generation;

    // ---- 跨執行緒共享（LOCK 保護） ----
    private static FullFramePayload pending;
    private static boolean workerRunning;
    private static Buffers back;
    private static boolean backFree = true;

    // ---- worker 執行緒專用 ----
    private static byte[] prevRgb;
    private static int prevBase = Integer.MIN_VALUE;
    private static int prevCols, prevRows, prevSrcW, prevSrcH;
    private static int prevGen = -1;
    private static byte[] scratch;
    private static int[] colSrc, rowSrc;
    private static int tableCols, tableRows, tableSrcW, tableSrcH;

    private FullColorCache() {
    }

    /** 一組全部地圖的 direct RGBA buffer（切成一張張 64KB 的 slice）。 */
    private static final class Buffers {
        int base;
        final int cols, rows, srcW, srcH;
        final ByteBuffer memory;
        final ByteBuffer[] tiles;

        Buffers(int base, int cols, int rows, int srcW, int srcH) {
            this.base = base;
            this.cols = cols;
            this.rows = rows;
            this.srcW = srcW;
            this.srcH = srcH;
            int total = cols * rows;
            this.memory = ByteBuffer.allocateDirect(total * RGBA_BYTES);
            this.tiles = new ByteBuffer[total];
            for (int i = 0; i < total; i++) {
                this.tiles[i] = memory.slice(i * RGBA_BYTES, RGBA_BYTES);
            }
        }
    }

    /** 收到新畫面（任何執行緒皆可呼叫），交給 worker 取樣。 */
    public static void onPayload(FullFramePayload payload) {
        synchronized (LOCK) {
            pending = payload;
            if (workerRunning) {
                return;
            }
            workerRunning = true;
        }
        WORKER.submit(FullColorCache::drainLoop);
    }

    private static void drainLoop() {
        while (true) {
            FullFramePayload p;
            synchronized (LOCK) {
                p = pending;
                pending = null;
                if (p == null) {
                    workerRunning = false;
                    return;
                }
            }
            try {
                process(p);
            } catch (Throwable t) {
                LOGGER.warn("Full-color sampler error", t);
            }
        }
    }

    private static void process(FullFramePayload p) {
        int base = p.baseMapId();
        int cols = p.columns();
        int rows = p.rows();
        int srcW = p.srcWidth();
        int srcH = p.srcHeight();
        byte[] rgb = p.rgb();
        if (cols <= 0 || rows <= 0 || srcW <= 0 || srcH <= 0) {
            return;
        }
        long totalL = (long) cols * rows;
        if (totalL <= 0 || totalL > 4096) {
            return;
        }
        if ((long) srcW * srcH * 3 > rgb.length) {
            return;
        }
        int total = (int) totalL;

        int gen;
        synchronized (LOCK) {
            gen = generation;
        }

        boolean fresh = prevGen != gen || prevRgb == null || prevRgb.length != rgb.length
                || prevBase != base || prevCols != cols || prevRows != rows
                || prevSrcW != srcW || prevSrcH != srcH;
        if (!fresh && Arrays.equals(prevRgb, rgb)) {
            return; // 整幀相同 → 不用做任何事
        }

        Buffers src;
        Buffers out;
        synchronized (LOCK) {
            while (!backFree) {
                try {
                    LOCK.wait();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
            if (generation != gen) {
                return;
            }
            backFree = false;
            src = front;
            out = back;
            if (out == null || out.cols != cols || out.rows != rows
                    || out.srcW != srcW || out.srcH != srcH) {
                out = new Buffers(base, cols, rows, srcW, srcH);
            } else {
                out.base = base;
            }
        }

        if (!fresh && (src == null || src.cols != cols || src.rows != rows
                || src.srcW != srcW || src.srcH != srcH)) {
            fresh = true;
        }

        if (colSrc == null || tableCols != cols || tableRows != rows
                || tableSrcW != srcW || tableSrcH != srcH) {
            int dstW = cols * TILE;
            int dstH = rows * TILE;
            colSrc = new int[dstW];
            for (int i = 0; i < dstW; i++) {
                colSrc[i] = Math.min(srcW - 1, (int) ((long) i * srcW / dstW));
            }
            rowSrc = new int[dstH];
            for (int i = 0; i < dstH; i++) {
                rowSrc[i] = Math.min(srcH - 1, (int) ((long) i * srcH / dstH));
            }
            tableCols = cols;
            tableRows = rows;
            tableSrcW = srcW;
            tableSrcH = srcH;
        }
        if (scratch == null) {
            scratch = new byte[RGBA_BYTES];
        }

        boolean[] changed = new boolean[total];
        boolean ok = false;
        try {
            for (int idx = 0; idx < total; idx++) {
                int col = idx % cols;
                int row = idx / cols;
                int colBase = col * TILE;
                int rowBase = row * TILE;
                boolean ch;
                if (fresh) {
                    ch = true;
                } else {
                    int x0 = colSrc[colBase];
                    int x1 = colSrc[colBase + TILE - 1];
                    int y0 = rowSrc[rowBase];
                    int y1 = rowSrc[rowBase + TILE - 1];
                    ch = regionChanged(prevRgb, rgb, srcW, x0, x1, y0, y1);
                }
                if (ch) {
                    byte[] dst = scratch;
                    int pos = 0;
                    for (int y = 0; y < TILE; y++) {
                        int rowOff = rowSrc[rowBase + y] * srcW;
                        for (int x = 0; x < TILE; x++) {
                            int sp = (rowOff + colSrc[colBase + x]) * 3;
                            dst[pos] = rgb[sp];
                            dst[pos + 1] = rgb[sp + 1];
                            dst[pos + 2] = rgb[sp + 2];
                            dst[pos + 3] = (byte) 0xFF;
                            pos += 4;
                        }
                    }
                    ByteBuffer buf = out.tiles[idx];
                    buf.clear();
                    buf.put(dst);
                    buf.position(0);
                } else {
                    // 未變化：back 目前是兩幀前的內容，直接從 front 複製上一幀的像素。
                    ByteBuffer buf = out.tiles[idx];
                    buf.put(0, src.tiles[idx], 0, RGBA_BYTES);
                }
                changed[idx] = ch;
            }
            if (prevRgb == null || prevRgb.length != rgb.length) {
                prevRgb = new byte[rgb.length];
            }
            System.arraycopy(rgb, 0, prevRgb, 0, rgb.length);
            prevBase = base;
            prevCols = cols;
            prevRows = rows;
            prevSrcW = srcW;
            prevSrcH = srcH;
            prevGen = gen;
            ok = true;
        } finally {
            if (!ok) {
                synchronized (LOCK) {
                    backFree = true;
                    LOCK.notifyAll();
                }
            }
        }

        final Buffers outF = out;
        final boolean[] changedF = changed;
        Minecraft.getInstance().execute(() -> publish(outF, base, changedF, gen));
    }

    private static boolean regionChanged(byte[] a, byte[] b, int srcW, int x0, int x1, int y0, int y1) {
        int rowBytes = (x1 - x0 + 1) * 3;
        for (int y = y0; y <= y1; y++) {
            int off = (y * srcW + x0) * 3;
            if (Arrays.mismatch(a, off, off + rowBytes, b, off, off + rowBytes) >= 0) {
                return true;
            }
        }
        return false;
    }

    /** 主執行緒：交換 front/back，並只通知有變化的地圖重新上傳紋理。 */
    private static void publish(Buffers out, int base, boolean[] changed, int gen) {
        synchronized (LOCK) {
            if (gen != generation) {
                backFree = true;
                LOCK.notifyAll();
                return;
            }
            Buffers old = front;
            front = out;
            back = (old != null && old.cols == out.cols && old.rows == out.rows
                    && old.srcW == out.srcW && old.srcH == out.srcH) ? old : null;
            backFree = true;
            LOCK.notifyAll();
        }
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            return;
        }
        MapTextureManager mtm = mc.getMapTextureManager();
        for (int idx = 0; idx < changed.length; idx++) {
            if (!changed[idx]) {
                continue;
            }
            MapId id = new MapId(base + idx);
            MapItemSavedData data = level.getMapData(id);
            if (data == null) {
                data = MapItemSavedData.createForClient((byte) 0, true, level.dimension());
                level.overrideMapData(id, data);
            }
            mtm.update(id, data);
        }
    }

    /** Render thread 呼叫：取得該 mapId 的 128x128 RGBA direct buffer，沒有則回 null。 */
    public static ByteBuffer getTileRgba(int mapId) {
        Buffers f = front;
        if (f == null) {
            return null;
        }
        int idx = mapId - f.base;
        if (idx < 0 || idx >= f.tiles.length) {
            return null;
        }
        return f.tiles[idx];
    }

    public static void clear() {
        synchronized (LOCK) {
            generation++;
            pending = null;
            front = null;
            backFree = true;
            LOCK.notifyAll();
        }
    }
}
