package com.videomap;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

/**
 * Reads VideoMap/config.properties. All values have safe defaults so
 * the mod works even when the file is missing or partially written.
 */
public final class ModConfig {
    private static ModConfig instance = new ModConfig();

    public double distance = 3.0;
    public int fps = 20;
    public double brightness = 1.0;
    public double minBrightness = 0.04;
    public boolean loop = true;
    public boolean allowAllPlayers = true;
    public int maxScreens = 4;
    public int maxFrames = 0;

    // Map wall: 30 columns x 17 rows of 128x128 maps = 3840x2160 (4K).
    public int columns = 30;
    public int rows = 17;
    public String backingBlock = "air";
    public boolean invisibleFrames = true;
    public boolean floatingFrames = true;
    public int dither = 12;
    public double saturation = 0.8;
    public String ffmpeg = "";

    public static ModConfig get() {
        return instance;
    }

    public static ModConfig load() {
        File file = new File("VideoMap", "config.properties");
        Properties props = new Properties();
        if (file.isFile()) {
            try (InputStreamReader reader =
                         new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8)) {
                props.load(reader);
            } catch (IOException e) {
                VideoMapMod.LOGGER.warn("Cannot read {}: {}", file, e.toString());
            }
        }

        // java.util.Properties does NOT support inline '#' comments: everything
        // after '=' becomes part of the value. Strip them so lines like
        // "invisible-frames=true # note" are parsed correctly.
        for (String key : props.stringPropertyNames()) {
            String value = props.getProperty(key);
            int comment = value.indexOf('#');
            if (comment >= 0) {
                value = value.substring(0, comment);
            }
            props.setProperty(key, value.trim());
        }

        ModConfig c = new ModConfig();
        c.distance = dbl(props, "distance", c.distance);
        c.fps = clampInt(intVal(props, "fps", c.fps), 1, 20);
        c.brightness = clampDbl(dbl(props, "brightness", c.brightness), 0.5, 2.0);
        c.minBrightness = clampDbl(dbl(props, "min-brightness", c.minBrightness), 0.0, 0.9);
        c.loop = bool(props, "loop", c.loop);
        c.allowAllPlayers = bool(props, "allow-all-players", c.allowAllPlayers);
        c.maxScreens = Math.max(1, intVal(props, "max-screens", c.maxScreens));
        c.maxFrames = intVal(props, "max-frames", c.maxFrames);
        c.columns = Math.max(1, intVal(props, "map-columns", c.columns));
        c.rows = Math.max(1, intVal(props, "map-rows", c.rows));
        c.backingBlock = str(props, "backing-block", c.backingBlock);
        c.invisibleFrames = bool(props, "invisible-frames", c.invisibleFrames);
        c.floatingFrames = bool(props, "floating-frames", c.floatingFrames);
        c.dither = clampInt(intVal(props, "dither-strength", c.dither), 0, 128);
        c.saturation = clampDbl(dbl(props, "saturation", c.saturation), 0.0, 3.0);
        c.ffmpeg = str(props, "ffmpeg", c.ffmpeg);

        instance = c;
        VideoMapMod.LOGGER.info(
                "Config loaded: wall {}x{} (3840x2160), {} fps, distance {}, "
                        + "invisible={}, floating={}, backing={}, dither={}",
                c.columns, c.rows, c.fps, c.distance,
                c.invisibleFrames, c.floatingFrames, c.backingBlock, c.dither);
        return c;
    }

    private static String str(Properties p, String key, String def) {
        String v = p.getProperty(key);
        return v == null || v.isBlank() ? def : v.trim();
    }

    private static double dbl(Properties p, String key, double def) {
        try {
            String v = p.getProperty(key);
            return v == null ? def : Double.parseDouble(v.trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private static int intVal(Properties p, String key, int def) {
        try {
            String v = p.getProperty(key);
            return v == null ? def : Integer.parseInt(v.trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private static boolean bool(Properties p, String key, boolean def) {
        String v = p.getProperty(key);
        return v == null ? def : Boolean.parseBoolean(v.trim());
    }

    private static int clampInt(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static double clampDbl(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
