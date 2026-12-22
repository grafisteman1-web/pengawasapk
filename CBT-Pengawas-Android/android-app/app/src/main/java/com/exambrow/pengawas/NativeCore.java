package com.exambrow.pengawas;

public final class NativeCore {
    private static volatile boolean loaded = false;

    static {
        try {
            System.loadLibrary("exambrow_core");
            loaded = true;
        } catch (Throwable t) {
            loaded = false;
        }
    }

    public static boolean isLoaded() {
        return loaded;
    }

    public static native String nativeGetEngineVersion();
    public static native void nativeResetState();
    public static native String nativeAnalyzeLiveJson(String liveJson, long localNowMs);
    public static native String nativeReportNetworkError(String detail);
    public static native long nativeCalibratedNowMs(long localNowMs);
    public static native short[] nativeSynthesizeBellPcm(int level, int sampleRate);
}