package com.videomap;

import java.io.File;
import java.util.Arrays;
import java.util.Comparator;

/** Resolves a /VMap name to something ffmpeg can read. */
public final class VideoSource {
    private static final String[] EXTENSIONS = {
            ".mp4", ".mov", ".m2ts", ".ts", ".webm", ".mkv", ".avi",
            ".gif", ".png", ".jpg", ".jpeg", ".bmp"
    };

    public final String input;
    public final boolean stillImage;

    private VideoSource(String input, boolean stillImage) {
        this.input = input;
        this.stillImage = stillImage;
    }

    public static VideoSource resolve(String name) {
        File dir = new File("VideoMap");

        File direct = new File(dir, name);
        if (direct.isFile()) {
            return new VideoSource(direct.getAbsolutePath(), isImage(name));
        }

        for (String ext : EXTENSIONS) {
            File f = new File(dir, name + ext);
            if (f.isFile()) {
                return new VideoSource(f.getAbsolutePath(), isImage(ext));
            }
        }

        // Image sequence folder: demo/0001.png, 0002.png, ...
        if (direct.isDirectory()) {
            File[] images = direct.listFiles(f -> f.isFile()
                    && f.getName().toLowerCase().endsWith(".png"));
            if (images != null && images.length > 0) {
                Arrays.sort(images, Comparator.comparing(File::getName));
                return new VideoSource(new File(direct, "%04d.png").getAbsolutePath(), false);
            }
        }
        return null;
    }

    private static boolean isImage(String name) {
        String lower = name.toLowerCase();
        return lower.endsWith(".png") || lower.endsWith(".jpg")
                || lower.endsWith(".jpeg") || lower.endsWith(".bmp")
                || lower.endsWith(".gif");
    }
}
