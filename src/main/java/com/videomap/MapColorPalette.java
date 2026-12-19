package com.videomap;

import net.minecraft.world.level.material.MapColor;

/**
 * Full 8-bit-per-channel RGB -> Minecraft map colour index lookup table.
 *
 * A map pixel byte is (MapColor.id << 2) | Brightness.id, and
 * MapColor.getColorFromPackedId(index) gives the ARGB colour the client draws.
 * There are only 252 usable colours, so a precise nearest-colour search matters.
 * This builds a 16.7M-entry table (16 MB) using linear-light (gamma-corrected)
 * perceptual distance, keeping per-pixel work to a single array read.
 *
 * To keep startup fast, we first compute a shortlist of the 16 nearest palette
 * colours for each 6-bit bucket, then refine every 8-bit value against only
 * those candidates instead of all 252 colours.
 */
public final class MapColorPalette {
    private static final int SHORTLIST = 16;

    /** Index: (r << 16) | (g << 8) | b, value: packed map colour byte. */
    public final byte[] lut = new byte[1 << 24];

    public MapColorPalette() {
        int[] argb = new int[256];
        for (int i = 0; i < 256; i++) {
            argb[i] = MapColor.getColorFromPackedId(i);
        }

        // sRGB -> linear light so distance matches human perception.
        float[] linear = new float[256];
        for (int i = 0; i < 256; i++) {
            double s = i / 255.0;
            linear[i] = (float) (s <= 0.04045 ? s / 12.92
                    : Math.pow((s + 0.055) / 1.055, 2.4));
        }

        boolean[] usable = new boolean[256];
        float[] pr = new float[256];
        float[] pg = new float[256];
        float[] pb = new float[256];
        for (int i = 0; i < 256; i++) {
            // MapColor.NONE (packed id 0..3) renders fully transparent.
            if (argb[i] == 0) {
                continue;
            }
            usable[i] = true;
            pr[i] = linear[(argb[i] >> 16) & 0xFF];
            pg[i] = linear[(argb[i] >> 8) & 0xFF];
            pb[i] = linear[argb[i] & 0xFF];
        }

        // Shortlist per 6-bit bucket: 262144 buckets x 16 candidates.
        int[] candidates = new int[(1 << 18) * SHORTLIST];
        int[] bestIdx = new int[SHORTLIST];
        float[] bestDist = new float[SHORTLIST];

        for (int rr = 0; rr < 64; rr++) {
            float lr = linear[Math.min(255, rr * 4 + 2)];
            for (int gg = 0; gg < 64; gg++) {
                float lg = linear[Math.min(255, gg * 4 + 2)];
                for (int bb = 0; bb < 64; bb++) {
                    float lb = linear[Math.min(255, bb * 4 + 2)];
                    for (int k = 0; k < SHORTLIST; k++) {
                        bestDist[k] = Float.MAX_VALUE;
                        bestIdx[k] = 4;
                    }

                    for (int i = 4; i < 256; i++) {
                        if (!usable[i]) {
                            continue;
                        }
                        float dr = lr - pr[i];
                        float dg = lg - pg[i];
                        float db = lb - pb[i];
                        float dist = 0.30f * dr * dr + 0.59f * dg * dg + 0.11f * db * db;
                        if (dist >= bestDist[SHORTLIST - 1]) {
                            continue;
                        }
                        int pos = SHORTLIST - 1;
                        while (pos > 0 && dist < bestDist[pos - 1]) {
                            bestDist[pos] = bestDist[pos - 1];
                            bestIdx[pos] = bestIdx[pos - 1];
                            pos--;
                        }
                        bestDist[pos] = dist;
                        bestIdx[pos] = i;
                    }

                    int base = ((rr << 12) | (gg << 6) | bb) * SHORTLIST;
                    for (int k = 0; k < SHORTLIST; k++) {
                        candidates[base + k] = bestIdx[k];
                    }
                }
            }
        }

        // Refine every full 8-bit RGB value against its bucket shortlist.
        for (int r = 0; r < 256; r++) {
            float lr = linear[r];
            int rb = r >> 2;
            for (int g = 0; g < 256; g++) {
                float lg = linear[g];
                int gb = g >> 2;
                int rowBase = ((rb << 12) | (gb << 6)) * SHORTLIST;
                for (int b = 0; b < 256; b++) {
                    float lb = linear[b];
                    int base = rowBase + (b >> 2) * SHORTLIST;
                    int best = candidates[base];
                    float bestDistance = Float.MAX_VALUE;
                    for (int k = 0; k < SHORTLIST; k++) {
                        int i = candidates[base + k];
                        float dr = lr - pr[i];
                        float dg = lg - pg[i];
                        float db = lb - pb[i];
                        float dist = 0.30f * dr * dr + 0.59f * dg * dg + 0.11f * db * db;
                        if (dist < bestDistance) {
                            bestDistance = dist;
                            best = i;
                        }
                    }
                    lut[(r << 16) | (g << 8) | b] = (byte) best;
                }
            }
        }
    }
}
