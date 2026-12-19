package com.videomap;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundMapItemDataPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.decoration.GlowItemFrame;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.phys.Vec3;


import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** One player's 30x17 map wall and its playback state. */
public final class ScreenSession {
    private static final int TILE = 128;

    /** Shared worker pool for parallel pixel conversion across all sessions. */
    private static final int WORKERS_SIZE = Math.max(2, Math.min(8,
            Runtime.getRuntime().availableProcessors()));
    private static final ExecutorService WORKERS = Executors.newFixedThreadPool(
            WORKERS_SIZE, r -> {
                Thread t = new Thread(r, "videomap-worker");
                t.setDaemon(true);
                return t;
            });


    private final UUID owner;
    private final ServerLevel world;
    private final ModConfig config;
    private final VideoDecoder decoder;
    private final Tile[] tiles;
    private final Map<BlockPos, BlockState> originals = new HashMap<>();
    private final MapColorPalette palette = new MapColorPalette();
    private final int[] sourceX;
    private final int[] sourceY;
    private final byte[] ditherMap;
    private final Vec3 center;

    private int framesPlayed;
    private boolean closed;

    private static final class Tile {
        final MapId id;
        final ItemFrame frame;
        final byte[] colors = new byte[TILE * TILE];
        final byte[] prevColors = new byte[TILE * TILE];
        boolean hasPrev = false;
        final int srcX;
        final int srcY;

        Tile(MapId id, ItemFrame frame, int srcX, int srcY) {
            this.id = id;
            this.frame = frame;
            this.srcX = srcX;
            this.srcY = srcY;
        }
    }

    public ScreenSession(ServerPlayer player, VideoSource source, ModConfig config)
            throws IOException {
        this.owner = player.getUUID();
        this.world = player.level();
        this.config = config;
        int screenWidth = config.columns * TILE;
        this.sourceX = mapAxis(screenWidth, VideoDecoder.WIDTH);
        this.sourceY = mapAxis(config.rows * TILE, VideoDecoder.HEIGHT);
        this.ditherMap = new byte[VideoDecoder.WIDTH * VideoDecoder.HEIGHT];
        if (config.dither > 0) {
            for (int y = 0; y < VideoDecoder.HEIGHT; y++) {
                for (int x = 0; x < VideoDecoder.WIDTH; x++) {
                    ditherMap[y * VideoDecoder.WIDTH + x] =
                            (byte) ditherNoise(x, y);
                }
            }
        }
        this.tiles = new Tile[config.columns * config.rows];

        // Horizontal look direction (fall back to yaw when looking straight up/down).
        Vec3 look = player.getViewVector(1.0f);
        double fx = look.x;
        double fz = look.z;
        if (Math.abs(fx) < 1e-6 && Math.abs(fz) < 1e-6) {
            double rad = Math.toRadians(player.getYRot());
            fx = -Math.sin(rad);
            fz = Math.cos(rad);
        }
        double len = Math.hypot(fx, fz);
        fx /= len;
        fz /= len;

        int ix = 0;
        int iz = 0;
        if (Math.abs(fx) >= Math.abs(fz)) {
            ix = fx >= 0 ? 1 : -1;
        } else {
            iz = fz >= 0 ? 1 : -1;
        }
        // Frames attach to the wall face that points back toward the player.
        Direction facing;
        if (ix != 0) {
            facing = ix > 0 ? Direction.WEST : Direction.EAST;
        } else {
            facing = iz > 0 ? Direction.NORTH : Direction.SOUTH;
        }

        // Item frames are axis-aligned only. Use the dominant look axis so the
        // wall is a flat, square grid instead of a diagonal staircase.
        double rightX;
        double rightZ;
        double centerX;
        double centerZ;
        if (ix != 0) {
            // Wall plane is X = const; columns run along Z.
            rightX = 0;
            rightZ = ix;
            centerX = player.getX() + ix * config.distance;
            centerZ = player.getZ();
        } else {
            // Wall plane is Z = const; columns run along X.
            rightX = -iz;
            rightZ = 0;
            centerX = player.getX();
            centerZ = player.getZ() + iz * config.distance;
        }
        // A 17-block-tall wall centred on the eyes would be half underground,
        // so raise it until its bottom row is roughly at the player's feet.
        double centerY = Math.max(player.getEyeY(),
                player.getY() + (config.rows - 1) / 2.0);

        // 背板只在 floating-frames=false 時用到；用 reflection 查 air/black_concrete
        // 以相容 26.1~26.4.1 不同的 Blocks API。
        Block backing = null;
        try {
            Identifier id = Identifier.tryParse(config.backingBlock);
            if (id != null) {
                Object ref = BuiltInRegistries.BLOCK.get(id);
                // 26.3+ 回傳 Optional<Holder.Reference>，26.1/26.2 可能直接回傳 Block
                if (ref instanceof java.util.Optional<?> opt) {
                    Object value = opt.orElse(null);
                    if (value instanceof net.minecraft.core.Holder.Reference<?> holder) {
                        backing = (Block) holder.value();
                    } else if (value instanceof Block b) {
                        backing = b;
                    }
                } else if (ref instanceof Block b) {
                    backing = b;
                }
            }
        } catch (Exception ignored) {
        }
        BlockState backingState = backing != null ? backing.defaultBlockState() : null;

        for (int row = 0; row < config.rows; row++) {
            for (int col = 0; col < config.columns; col++) {
                int bx = (int) Math.round(centerX + rightX * (col - (config.columns - 1) / 2.0));
                int by = (int) Math.round(centerY + ((config.rows - 1) / 2.0 - row));
                int bz = (int) Math.round(centerZ + rightZ * (col - (config.columns - 1) / 2.0));
                BlockPos wallPos = new BlockPos(bx, by, bz);
                // In 26.4 an ItemFrame's `pos` is the air block it occupies, not the
                // block it is attached to. survives() checks the block behind it.
                BlockPos framePos = wallPos.relative(facing);

                if (!config.floatingFrames) {
                    originals.put(wallPos, world.getBlockState(wallPos));
                    originals.put(framePos, world.getBlockState(framePos));
                    world.setBlock(wallPos, backingState, 3);
                    world.setBlock(framePos, Blocks.AIR.defaultBlockState(), 3);
                }

                ItemStack mapStack = MapItem.create(world, bx, bz, (byte) 0, true, false);
                MapId id = mapStack.get(DataComponents.MAP_ID);

                // Glow frames render their map at full brightness (15728850)
                // instead of being darkened by world light.
                ItemFrame frame = new GlowItemFrame(world, framePos, facing);
                if (config.floatingFrames) {
                    ((FixedFrameAccess) frame).particleMap4k$setFixed(true);
                }
                frame.setItem(mapStack);
                world.addFreshEntity(frame);
                // Set again after spawning so the tracked data is marked dirty
                // and definitely synced to clients.
                frame.setInvisible(config.invisibleFrames);

                tiles[row * config.columns + col] =
                        new Tile(id, frame, col * TILE, row * TILE);
            }
        }

        BlockPos middle = tiles[tiles.length / 2].frame.blockPosition();
        this.center = new Vec3(middle.getX(), middle.getY(), middle.getZ());
        this.decoder = new VideoDecoder(resolveFfmpeg(config), source, config.fps, config.loop);
    }

    private static int[] mapAxis(int dstSize, int srcSize) {
        int[] map = new int[dstSize];
        for (int i = 0; i < dstSize; i++) {
            map[i] = Math.min(srcSize - 1, i * srcSize / dstSize);
        }
        return map;
    }

    private static String resolveFfmpeg(ModConfig config) {
        if (!config.ffmpeg.isBlank()) {
            return config.ffmpeg;
        }
        File local = new File("VideoMap", "ffmpeg.exe");
        if (local.isFile()) {
            return local.getAbsolutePath();
        }
        local = new File("VideoMap", "ffmpeg");
        if (local.isFile()) {
            return local.getAbsolutePath();
        }
        return "ffmpeg";
    }

    public UUID getOwner() {
        return owner;
    }

    public boolean isClosed() {
        return closed;
    }

    /** Pulls one decoded frame and pushes every 128x128 tile to nearby players. */
    public void applyNextFrame() {
        if (closed) {
            return;
        }
        byte[] frame = decoder.poll();
        if (frame == null) {
            return;
        }
        framesPlayed++;

        // 多執行緒平行轉換 510 個地圖區塊的像素，降低主執行緒阻塞時間。
        int threads = WORKERS_SIZE;
        int chunk = (tiles.length + threads - 1) / threads;
        CountDownLatch latch = new CountDownLatch(threads);
        for (int t = 0; t < threads; t++) {
            final int start = t * chunk;
            final int end = Math.min(tiles.length, start + chunk);
            if (start >= end) {
                latch.countDown();
                continue;
            }
            WORKERS.submit(() -> {
                try {
                    for (int i = start; i < end; i++) {
                        processTile(tiles[i], frame);
                    }
                } catch (Exception e) {
                    VideoMapMod.LOGGER.warn("worker tile processing failed", e);
                } finally {
                    latch.countDown();
                }
            });
        }

        try {
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        // 封包必須在主執行緒傳送（Minecraft 執行緒模型）。
        // 每幀完整更新所有地圖（避免撕裂），只跳過與上一幀完全相同的區塊。
        // 降低 fps 可控制每秒封包總量，避免塞爆連線。
        for (Tile tile : tiles) {
            if (tile.hasPrev && java.util.Arrays.equals(tile.colors, tile.prevColors)) {
                continue;
            }
            ClientboundMapItemDataPacket packet = new ClientboundMapItemDataPacket(
                    tile.id, (byte) 0, true, List.of(),
                    new MapItemSavedData.MapPatch(0, 0, TILE, TILE, tile.colors));
            for (ServerPlayer player : world.players()) {
                if (player.position().distanceTo(center) <= 128.0) {
                    player.connection.send(packet);
                }
            }
            System.arraycopy(tile.colors, 0, tile.prevColors, 0, TILE * TILE);
            tile.hasPrev = true;
        }

        decoder.release(frame);

        if (config.maxFrames > 0 && framesPlayed >= config.maxFrames) {
            stop();
        } else if (decoder.hasEnded() && decoder.isQueueEmpty()) {
            // ffmpeg reached EOF with looping disabled: keep last frame shown.
            stop();
        }
    }

    /** 單一地圖區塊的像素轉換（在 worker 執行緒執行）。 */
    private void processTile(Tile tile, byte[] frame) {
        double brightness = config.brightness;
        int minLum = (int) (config.minBrightness * 255.0);
        int dither = config.dither;
        byte[] colors = tile.colors;
        for (int y = 0; y < TILE; y++) {
            int srcRow = sourceY[tile.srcY + y] * VideoDecoder.WIDTH;
            int dst = y * TILE;
            for (int x = 0; x < TILE; x++) {
                int srcIdx = srcRow + sourceX[tile.srcX + x];
                int p = srcIdx * 3;
                int r = frame[p] & 0xFF;
                int g = frame[p + 1] & 0xFF;
                int b = frame[p + 2] & 0xFF;

                int lum = (77 * r + 150 * g + 29 * b) >> 8;
                if (lum < minLum) {
                    r = g = b = 0;
                } else if (brightness != 1.0) {
                    r = clamp(r * brightness);
                    g = clamp(g * brightness);
                    b = clamp(b * brightness);
                }

                if (dither > 0 && lum > 10) {
                    int amount = (int) (dither * Math.min(1.0, lum / 64.0));
                    int d = ditherMap[srcIdx] * amount / 128;
                    r = clamp(r + d);
                    g = clamp(g + d);
                    b = clamp(b + d);
                }

                colors[dst + x] = palette.lut[(r << 16) | (g << 8) | b];
            }
        }
    }

    /** Stable per-pixel noise in -128..127; no repeating pattern, so no moiré. */
    private static int ditherNoise(int x, int y) {
        int h = x * 374761393 + y * 668265263;
        h = (h ^ (h >>> 13)) * 1274126177;
        h ^= h >>> 16;
        return (h & 255) - 128;
    }

    private static int clamp(double v) {
        if (v <= 0) return 0;
        if (v >= 255) return 255;
        return (int) v;
    }

    /** Removes frames, stops ffmpeg and restores every changed block. */
    public void stop() {
        if (closed) {
            return;
        }
        closed = true;
        decoder.close();
        for (Tile tile : tiles) {
            tile.frame.discard();
        }
        for (Map.Entry<BlockPos, BlockState> entry : originals.entrySet()) {
            world.setBlock(entry.getKey(), entry.getValue(), 3);
        }
        originals.clear();
    }
}
