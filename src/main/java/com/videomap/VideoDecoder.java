package com.videomap;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Decodes frames with ffmpeg into a raw RGB24 pipe.
 * Output is 960x540 (1.5 MB/frame) instead of 4K (25 MB/frame): reading 25 MB
 * from a Windows process pipe took ~670 ms, while 1.5 MB is fast. Java then
 * upscales to the 4K map grid during colour conversion.
 * Buffers are reused to avoid GC pressure.
 */
public final class VideoDecoder implements AutoCloseable {
    public static final int WIDTH = 960;
    public static final int HEIGHT = 540;
    private static final int BUFFERS = 2;

    private final Process process;
    private final DataInputStream in;
    private final ArrayBlockingQueue<byte[]> queue;
    private final ArrayBlockingQueue<byte[]> free;
    private final Thread thread;
    private final int frameSize;
    private volatile boolean running = true;
    private volatile boolean ended = false;

    public VideoDecoder(String ffmpegPath, VideoSource source, int fps, boolean loop)
            throws IOException {
        this.frameSize = WIDTH * HEIGHT * 3;

        List<String> cmd = new ArrayList<>();
        cmd.add(ffmpegPath);
        cmd.add("-hide_banner");
        cmd.add("-loglevel");
        cmd.add("error");
        cmd.add("-nostdin");
        // 用 CUDA 硬體解碼 4K HEVC，大幅降低 CPU 使用
        // （避免 Minecraft 主執行緒被餓死）。不支援時自動回退 CPU。
        cmd.add("-hwaccel");
        cmd.add("cuda");
        // 限制 ffmpeg 只會用 2 個執行緒解碼，避免 4K HEVC 吃光 CPU
        // 讓 Minecraft 主執行緒被餓死（MSPT 200ms）。
        cmd.add("-threads");
        cmd.add("2");
        if (loop && !source.stillImage) {
            cmd.add("-stream_loop");
            cmd.add("-1");
        }
        if (source.stillImage) {
            cmd.add("-loop");
            cmd.add("1");
        }
        if (source.input.endsWith("%04d.png")) {
            cmd.add("-framerate");
            cmd.add(String.valueOf(fps));
        }
        // 按真實幀率解碼，不要全速狂解（pipe 無節流會讓 ffmpeg 吃滿 CPU）。
        cmd.add("-re");
        cmd.add("-i");
        cmd.add(source.input);
        cmd.add("-an");
        cmd.add("-vf");
        cmd.add("fps=" + fps + ",scale=" + WIDTH + ":" + HEIGHT
                + ":flags=lanczos,unsharp=5:5:1.0:5:5:0.0");
        cmd.add("-f");
        cmd.add("rawvideo");
        cmd.add("-pix_fmt");
        cmd.add("rgb24");
        cmd.add("pipe:1");

        ProcessBuilder pb = new ProcessBuilder(cmd);
        // HEVC 解碼錯誤會瘋狂輸出塞爆 console；導到 DISCARD 避免拖慢伺服器。
        pb.redirectError(ProcessBuilder.Redirect.DISCARD);
        this.process = pb.start();
        this.in = new DataInputStream(new BufferedInputStream(process.getInputStream(), 1 << 16));
        this.queue = new ArrayBlockingQueue<>(BUFFERS);
        this.free = new ArrayBlockingQueue<>(BUFFERS);
        for (int i = 0; i < BUFFERS; i++) {
            free.add(new byte[frameSize]);
        }
        this.thread = new Thread(this::readLoop, "pr-ffmpeg-decoder");
        this.thread.setDaemon(true);
        this.thread.start();
    }

    private void readLoop() {
        try {
            while (running) {
                byte[] frame = free.take();
                in.readFully(frame);
                while (running) {
                    if (queue.offer(frame, 200, TimeUnit.MILLISECONDS)) {
                        break;
                    }
                }
            }
        } catch (IOException | InterruptedException e) {
            // Normal when the process is destroyed on stop.
        } finally {
            ended = true;
        }
    }

    public byte[] poll() {
        return queue.poll();
    }

    /** Returns a consumed frame to the pool for reuse. */
    public void release(byte[] frame) {
        free.offer(frame);
    }

    public boolean hasEnded() {
        return ended;
    }

    public boolean isQueueEmpty() {
        return queue.isEmpty();
    }

    @Override
    public void close() {
        running = false;
        thread.interrupt();
        process.destroy();
        try {
            in.close();
        } catch (IOException ignored) {
        }
        queue.clear();
        free.clear();
    }
}
