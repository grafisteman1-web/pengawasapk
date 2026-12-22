package com.exambrow.pengawas;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class BellPlayer {
    private static final int SAMPLE_RATE = 44100;
    private static final ExecutorService AUDIO_EXEC = Executors.newSingleThreadExecutor();

    public static void ringBell(Context ctx, int level, boolean bypassSilent, boolean vibrate) {
        if (level <= 0 || !NativeCore.isLoaded()) return;
        final Context appCtx = ctx.getApplicationContext();

        if (vibrate) {
            triggerVibration(appCtx, level);
        }

        AUDIO_EXEC.execute(() -> {
            try {
                short[] pcm = NativeCore.nativeSynthesizeBellPcm(level, SAMPLE_RATE);
                if (pcm == null || pcm.length == 0) return;

                int usage = (level >= 3 && bypassSilent)
                        ? AudioAttributes.USAGE_ALARM
                        : AudioAttributes.USAGE_NOTIFICATION_EVENT;

                AudioAttributes attrs = new AudioAttributes.Builder()
                        .setUsage(usage)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build();

                AudioFormat fmt = new AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build();

                int byteLen = pcm.length * 2;
                AudioTrack track = new AudioTrack(
                        attrs, fmt, byteLen, AudioTrack.MODE_STATIC, 0
                );
                track.write(pcm, 0, pcm.length);
                track.play();

                long playMs = (long) ((pcm.length * 1000.0) / SAMPLE_RATE) + 150L;
                Thread.sleep(playMs);
                track.stop();
                track.release();
            } catch (Throwable ignored) {
            }
        });
    }

    private static void triggerVibration(Context ctx, int level) {
        try {
            Vibrator v = (Vibrator) ctx.getSystemService(Context.VIBRATOR_SERVICE);
            if (v == null || !v.hasVibrator()) return;
            long[] pattern;
            if (level >= 3) {
                pattern = new long[]{0, 320, 120, 320, 120, 420};
            } else if (level == 2) {
                pattern = new long[]{0, 220, 120, 220};
            } else {
                pattern = new long[]{0, 140};
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createWaveform(pattern, -1));
            } else {
                v.vibrate(pattern, -1);
            }
        } catch (Throwable ignored) {
        }
    }
}