package probe;

// THROWAWAY SPIKE: probes which Camera2 controls the Galaxy A55 really honors.
// Results go to logcat with tag CAMPROBE. Not the base for the real app.

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.*;
import android.hardware.camera2.params.ColorSpaceTransform;
import android.hardware.camera2.params.RggbChannelVector;
import android.hardware.camera2.params.TonemapCurve;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaRecorder;
import java.io.File;
import android.media.MediaCodecList;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;
import android.view.Surface;
import android.view.TextureView;
import android.widget.TextView;
import android.widget.LinearLayout;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.function.Consumer;

public class MainActivity extends Activity {
    static final String T = "CAMPROBE";
    TextureView tv;
    TextView status;
    Handler bg, cb;
    CameraDevice cam;
    CameraCaptureSession session;
    volatile TotalCaptureResult last;
    CameraCharacteristics ch;
    String camId = "0";

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        String sf = getIntent().getStringExtra("statfile");
        if (sf != null) { new Thread(() -> { statFile(sf); finish(); }).start(); return; }
        String id = getIntent().getStringExtra("cam");
        if (id != null) camId = id;
        LinearLayout l = new LinearLayout(this);
        tv = new TextureView(this);
        status = new TextView(this);
        status.setTextSize(18);
        l.addView(tv, new LinearLayout.LayoutParams(960, 540));
        l.addView(status);
        setContentView(l);
        HandlerThread ht = new HandlerThread("probe"); ht.start(); bg = new Handler(ht.getLooper());
        HandlerThread hc = new HandlerThread("cb"); hc.start(); cb = new Handler(hc.getLooper()); // callbacks must not run on the blocked probe thread
        tv.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            public void onSurfaceTextureAvailable(SurfaceTexture s, int w, int h) { bg.post(MainActivity.this::run); }
            public void onSurfaceTextureSizeChanged(SurfaceTexture s, int w, int h) {}
            public boolean onSurfaceTextureDestroyed(SurfaceTexture s) { return true; }
            public void onSurfaceTextureUpdated(SurfaceTexture s) {}
        });
    }

    void log(String s) { Log.i(T, s); runOnUiThread(() -> status.setText(s)); }

    static <X> CaptureRequest.Key<X> rk(String n, Class<X> c) { return new CaptureRequest.Key<>(n, c); }
    static <X> CaptureResult.Key<X> sk(String n, Class<X> c) { return new CaptureResult.Key<>(n, c); }
    static <X> CameraCharacteristics.Key<X> ck(String n, Class<X> c) { return new CameraCharacteristics.Key<>(n, c); }

    void run() {
        try {
            CameraManager cm = getSystemService(CameraManager.class);
            log("cameraIdList=" + Arrays.toString(cm.getCameraIdList()) + " probing=" + camId);
            ch = cm.getCameraCharacteristics(camId);
            dumpStatic();
            dumpCodecs();
            if (getIntent().hasExtra("rec")) recMode(cm); else { open(cm); runTests(); }
            log("DONE");
        } catch (Throwable e) { Log.e(T, "fatal", e); log("FATAL " + e); }
        finally { if (cam != null) cam.close(); }
    }

    void dumpStatic() {
        List<String> names = new ArrayList<>();
        for (CaptureRequest.Key<?> k : ch.getAvailableCaptureRequestKeys()) names.add(k.getName());
        log("requestKeys(java)=" + names);
        String[][] ints = {
            {"samsung.android.control.colorTemperatureRange"}, {"samsung.android.control.wbLevelRange"},
            {"samsung.android.control.awbAvailableModes"}, {"samsung.android.control.meteringAvailableMode"},
            {"samsung.android.lens.info.focusLensInfo"}, {"samsung.android.sensor.info.sensitivityRange"},
            {"samsung.android.control.liveHdrAvailableModes"}, {"samsung.android.control.colorSpaceAvailableModes"},
            {"samsung.android.control.liveHdrLevelRange"}};
        for (String[] n : ints) {
            try { log("static " + n[0] + "=" + Arrays.toString(ch.get(ck(n[0], int[].class)))); }
            catch (Throwable e) { log("static " + n[0] + " ERR " + e.getMessage()); }
        }
        try { log("static samsung exposureTimeRange=" + Arrays.toString(ch.get(ck("samsung.android.sensor.info.exposureTimeRange", long[].class)))); }
        catch (Throwable e) { log("static samsung exposureTimeRange ERR " + e.getMessage()); }
        log("static dynamicRangeProfiles=" + ch.get(CameraCharacteristics.REQUEST_AVAILABLE_DYNAMIC_RANGE_PROFILES));
    }

    void dumpCodecs() {
        for (MediaCodecInfo ci : new MediaCodecList(MediaCodecList.ALL_CODECS).getCodecInfos()) {
            if (!ci.isEncoder()) continue;
            for (String t : ci.getSupportedTypes()) {
                if (!t.startsWith("video/")) continue;
                StringBuilder p = new StringBuilder();
                for (MediaCodecInfo.CodecProfileLevel pl : ci.getCapabilitiesForType(t).profileLevels) p.append(pl.profile).append('/');
                log("codec " + ci.getName() + " " + t + " profiles=" + p);
            }
        }
    }

    void open(CameraManager cm) throws Exception {
        CountDownLatch l1 = new CountDownLatch(1);
        cm.openCamera(camId, new CameraDevice.StateCallback() {
            public void onOpened(CameraDevice c) { cam = c; l1.countDown(); }
            public void onDisconnected(CameraDevice c) { log("disconnected"); }
            public void onError(CameraDevice c, int e) { log("camera error " + e); l1.countDown(); }
        }, cb);
        l1.await();
        SurfaceTexture st = tv.getSurfaceTexture();
        st.setDefaultBufferSize(1280, 720);
        Surface s = new Surface(st);
        CountDownLatch l2 = new CountDownLatch(1);
        cam.createCaptureSession(Arrays.asList(s), new CameraCaptureSession.StateCallback() {
            public void onConfigured(CameraCaptureSession c) { session = c; l2.countDown(); }
            public void onConfigureFailed(CameraCaptureSession c) { log("configure failed"); l2.countDown(); }
        }, cb);
        l2.await();
        surface = s;
    }
    Surface surface;

    // --- recording probe: does the ISP curve / ISO reach the recorded file? ---
    Surface ps; MediaRecorder rec; File clip;

    MediaRecorder prepRec(String name) throws Exception {
        clip = new File(getExternalFilesDir(null), name + ".mp4");
        MediaRecorder r = new MediaRecorder(this);
        r.setAudioSource(MediaRecorder.AudioSource.CAMCORDER);
        r.setVideoSource(MediaRecorder.VideoSource.SURFACE);
        r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
        r.setOutputFile(clip);
        r.setVideoEncoder(MediaRecorder.VideoEncoder.HEVC);
        r.setVideoSize(vw, vh);
        r.setVideoFrameRate(fps);
        r.setVideoEncodingBitRate(bitrate);
        r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
        r.setAudioSamplingRate(48000);
        r.setAudioEncodingBitRate(192000);
        r.setInputSurface(ps);
        r.prepare();
        return r;
    }

    int vw = 3840, vh = 2160, fps = 30, bitrate = 80_000_000; long clipMs = 3000;

    void recMode(CameraManager cm) throws Exception {
        String sz = getIntent().getStringExtra("size");
        if (sz != null) { String[] p = sz.split("x"); vw = Integer.parseInt(p[0]); vh = Integer.parseInt(p[1]); }
        fps = getIntent().getIntExtra("fps", 30);
        bitrate = getIntent().getIntExtra("bitrate", 80_000_000);
        boolean longClip = getIntent().hasExtra("long");
        log("REC params " + vw + "x" + vh + " fps=" + fps + " bitrate=" + bitrate + " long=" + longClip);
        CountDownLatch l1 = new CountDownLatch(1);
        cm.openCamera(camId, new CameraDevice.StateCallback() {
            public void onOpened(CameraDevice c) { cam = c; l1.countDown(); }
            public void onDisconnected(CameraDevice c) { log("disconnected"); }
            public void onError(CameraDevice c, int e) { log("camera error " + e); l1.countDown(); }
        }, cb);
        l1.await();
        SurfaceTexture st = tv.getSurfaceTexture();
        st.setDefaultBufferSize(1920, 1080);
        surface = new Surface(st);
        ps = MediaCodec.createPersistentInputSurface();
        rec = prepRec(longClip ? "rec_long_" + bitrate : "rec_auto");
        CountDownLatch l2 = new CountDownLatch(1);
        cam.createCaptureSession(Arrays.asList(surface, ps), new CameraCaptureSession.StateCallback() {
            public void onConfigured(CameraCaptureSession c) { session = c; l2.countDown(); }
            public void onConfigureFailed(CameraCaptureSession c) { log("REC configure failed (4K + 1080p preview)"); l2.countDown(); }
        }, cb);
        l2.await();
        if (session == null) return;
        log("REC session ok: " + vw + "x" + vh + " record + 1080p preview");
        if (longClip) { clipMs = 60_000; clip("rec_long_" + bitrate, b -> {}); return; }
        float[] logc = new float[64];
        for (int i = 0; i < 32; i++) {
            float x = i / 31f;
            logc[2 * i] = x;
            logc[2 * i + 1] = (float) (0.09 + 0.81 * Math.log(8 * x + 1) / Math.log(9));
        }
        clip("rec_auto", b -> {});
        clip("rec_log", b -> { b.set(CaptureRequest.TONEMAP_MODE, CaptureRequest.TONEMAP_MODE_CONTRAST_CURVE);
            b.set(CaptureRequest.TONEMAP_CURVE, new TonemapCurve(logc, logc, logc)); });
        clip("rec_iso100", b -> manual(b, 10_000_000L, 100));
        clip("rec_iso1600", b -> manual(b, 10_000_000L, 1600));
        clip("rec_edge_nr_off", b -> { b.set(CaptureRequest.EDGE_MODE, 0); b.set(CaptureRequest.NOISE_REDUCTION_MODE, 0); });
        clip("rec_fdur", b -> { b.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF);
            b.set(CaptureRequest.SENSOR_EXPOSURE_TIME, 10_000_000L); b.set(CaptureRequest.SENSOR_FRAME_DURATION, 1_000_000_000L / fps); });
        clip("rec_auto_end", b -> {});
        log("REC files in " + getExternalFilesDir(null));
    }

    void clip(String name, Test m) {
        try {
            if (rec == null) rec = prepRec(name);
            CaptureRequest.Builder b = cam.createCaptureRequest(CameraDevice.TEMPLATE_RECORD);
            b.addTarget(surface); b.addTarget(ps);
            b.set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO);
            b.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO);
            b.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, new android.util.Range<>(fps, fps));
            m.mod(b);
            session.setRepeatingRequest(b.build(), new CameraCaptureSession.CaptureCallback() {
                public void onCaptureCompleted(CameraCaptureSession s, CaptureRequest r, TotalCaptureResult res) { last = res; }
            }, cb);
            Thread.sleep(1500);
            rec.start();
            Thread.sleep(clipMs);
            rec.stop(); rec.release(); rec = null;
            stats(name);
            TotalCaptureResult r = last;
            log("REC " + name + " size=" + clip.length() + " frameDur=" + r.get(CaptureResult.SENSOR_FRAME_DURATION) + " exp=" + r.get(CaptureResult.SENSOR_EXPOSURE_TIME) + " iso=" + r.get(CaptureResult.SENSOR_SENSITIVITY)
                + " tonemap=" + r.get(CaptureResult.TONEMAP_MODE) + " edge=" + r.get(CaptureResult.EDGE_MODE) + " nr=" + r.get(CaptureResult.NOISE_REDUCTION_MODE));
        } catch (Throwable e) { Log.e(T, "rec", e); log("REC " + name + " EXCEPTION " + e); if (rec != null) { rec.release(); rec = null; } }
    }

    // Acceptance: every track's format, the video's frame count/bitrate, and the centre luma of the frame at 2 s.
    void statFile(String path) {
        try {
            android.media.MediaExtractor ex = new android.media.MediaExtractor();
            ex.setDataSource(path);
            StringBuilder sb = new StringBuilder("FILE " + path);
            int v = -1;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                android.media.MediaFormat f = ex.getTrackFormat(i);
                String m = f.getString(android.media.MediaFormat.KEY_MIME);
                if (m.startsWith("video/")) { v = i; sb.append(" video=").append(m).append(' ').append(f.getInteger("width")).append('x').append(f.getInteger("height")); }
                else sb.append(" audio=").append(m).append(" ch=").append(f.getInteger(android.media.MediaFormat.KEY_CHANNEL_COUNT)).append(" hz=").append(f.getInteger(android.media.MediaFormat.KEY_SAMPLE_RATE));
            }
            ex.selectTrack(v);
            java.nio.ByteBuffer buf = java.nio.ByteBuffer.allocate(16 << 20);
            long frames = 0, bytes = 0, first = -1, lastTs = 0; int n;
            while ((n = ex.readSampleData(buf, 0)) >= 0) { long t = ex.getSampleTime(); if (first < 0) first = t; lastTs = t; frames++; bytes += n; ex.advance(); }
            ex.release();
            double sec = (lastTs - first) / 1e6;
            sb.append(String.format(" frames=%d fps=%.2f videoMbps=%.1f", frames, (frames - 1) / sec, bytes * 8 / sec / 1e6));
            android.media.MediaMetadataRetriever r = new android.media.MediaMetadataRetriever();
            r.setDataSource(path);
            Bitmap bm = r.getFrameAtTime(2_000_000, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            r.release();
            int w = bm.getWidth(), h = bm.getHeight(); double sy = 0; int c = 0;
            for (int j = h * 2 / 5; j < h * 3 / 5; j += 4) for (int i = w * 2 / 5; i < w * 3 / 5; i += 4) {
                int px = bm.getPixel(i, j); sy += 0.2126 * ((px >> 16) & 255) + 0.7152 * ((px >> 8) & 255) + 0.0722 * (px & 255); c++;
            }
            sb.append(String.format(" centerY=%.1f", sy / c));
            Log.i(T, sb.toString());
        } catch (Throwable e) { Log.e(T, "STATFILE " + path + " ERR " + e); }
    }

    // Frame count and video bitrate measured on the phone, so big clips never cross the slow Wi-Fi adb link.
    void stats(String name) {
        try {
            android.media.MediaExtractor ex = new android.media.MediaExtractor();
            ex.setDataSource(clip.getPath());
            for (int i = 0; i < ex.getTrackCount(); i++)
                if (ex.getTrackFormat(i).getString(android.media.MediaFormat.KEY_MIME).startsWith("video/")) ex.selectTrack(i);
            java.nio.ByteBuffer buf = java.nio.ByteBuffer.allocate(16 << 20);
            long frames = 0, bytes = 0, first = -1, lastTs = 0;
            int n;
            while ((n = ex.readSampleData(buf, 0)) >= 0) {
                long t = ex.getSampleTime(); if (first < 0) first = t; lastTs = t;
                frames++; bytes += n; ex.advance();
            }
            ex.release();
            double sec = (lastTs - first) / 1e6;
            log(String.format("STATS %s frames=%d span=%.2fs fps=%.2f videoMbps=%.1f", name, frames, sec, (frames - 1) / sec, bytes * 8 / sec / 1e6));
        } catch (Throwable e) { log("STATS " + name + " ERR " + e); }
    }

    void apply(String name, Consumer<CaptureRequest.Builder> mod) throws Exception {
        CaptureRequest.Builder b = cam.createCaptureRequest(CameraDevice.TEMPLATE_RECORD);
        b.addTarget(surface);
        b.set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO);
        b.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO);
        mod.accept(b);
        last = null;
        session.setRepeatingRequest(b.build(), new CameraCaptureSession.CaptureCallback() {
            public void onCaptureCompleted(CameraCaptureSession s, CaptureRequest r, TotalCaptureResult res) { last = res; }
        }, cb);
        Thread.sleep(2500);
        measure(name);
    }

    void measure(String name) throws Exception {
        Bitmap[] out = new Bitmap[1];
        CountDownLatch l = new CountDownLatch(1);
        runOnUiThread(() -> { out[0] = tv.getBitmap(320, 180); l.countDown(); });
        l.await();
        Bitmap bm = out[0];
        int w = bm.getWidth(), h = bm.getHeight();
        int[] px = new int[w * h];
        bm.getPixels(px, 0, w, 0, 0, w, h);
        double sr = 0, sg = 0, sb = 0, sy = 0, syy = 0, lap = 0;
        double[] y = new double[px.length];
        for (int i = 0; i < px.length; i++) {
            int c = px[i]; int r = (c >> 16) & 255, g = (c >> 8) & 255, bl = c & 255;
            sr += r; sg += g; sb += bl;
            y[i] = 0.2126 * r + 0.7152 * g + 0.0722 * bl; sy += y[i]; syy += y[i] * y[i];
        }
        for (int j = 1; j < h - 1; j++) for (int i = 1; i < w - 1; i++) {
            int k = j * w + i;
            lap += Math.abs(4 * y[k] - y[k - 1] - y[k + 1] - y[k - w] - y[k + w]);
        }
        int n = px.length;
        double mean = sy / n, sd = Math.sqrt(syy / n - mean * mean);
        TotalCaptureResult r = last;
        String res = r == null ? "noResult" :
            "exp=" + r.get(CaptureResult.SENSOR_EXPOSURE_TIME) + " iso=" + r.get(CaptureResult.SENSOR_SENSITIVITY)
            + " ae=" + r.get(CaptureResult.CONTROL_AE_MODE) + " af=" + r.get(CaptureResult.CONTROL_AF_MODE)
            + " focusDist=" + r.get(CaptureResult.LENS_FOCUS_DISTANCE) + " awb=" + r.get(CaptureResult.CONTROL_AWB_MODE)
            + " gains=" + r.get(CaptureResult.COLOR_CORRECTION_GAINS) + " tonemap=" + r.get(CaptureResult.TONEMAP_MODE)
            + " edge=" + r.get(CaptureResult.EDGE_MODE) + " nr=" + r.get(CaptureResult.NOISE_REDUCTION_MODE)
            + " frameDur=" + r.get(CaptureResult.SENSOR_FRAME_DURATION)
            + " sKelvin=" + safe(r, "samsung.android.control.colorTemperature")
            + " sLensPos=" + safe(r, "samsung.android.lens.focusLensPos")
            + " sExpInt=" + safeL(r, "samsung.android.sensor.exposureTimeInternal")
            + " sIsoInt=" + safe(r, "samsung.android.sensor.sensitivityInternal");
        log(String.format("TEST %-22s luma=%6.1f sd=%5.1f sharp=%6.2f R=%5.1f G=%5.1f B=%5.1f | %s",
            name, mean, sd, lap / ((w - 2) * (h - 2)), sr / n, sg / n, sb / n, res));
    }

    static String safe(CaptureResult r, String n) { try { return String.valueOf(r.get(sk(n, Integer.class))); } catch (Throwable e) { return "ERR"; } }
    static String safeL(CaptureResult r, String n) { try { return String.valueOf(r.get(sk(n, Long.class))); } catch (Throwable e) { return "ERR"; } }

    interface Test { void mod(CaptureRequest.Builder b); }
    void t(String name, Test m) {
        try { apply(name, m::mod); } catch (Throwable e) { log("TEST " + name + " EXCEPTION " + e); }
    }

    void manual(CaptureRequest.Builder b, long exp, int iso) {
        b.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF);
        b.set(CaptureRequest.SENSOR_EXPOSURE_TIME, exp);
        b.set(CaptureRequest.SENSOR_SENSITIVITY, iso);
        b.set(CaptureRequest.SENSOR_FRAME_DURATION, 33_333_333L);
    }

    void runTests() {
        CaptureRequest.Key<Integer> kelvin = rk("samsung.android.control.colorTemperature", Integer.class);
        CaptureRequest.Key<Integer> lensPos = rk("samsung.android.lens.focusLensPos", Integer.class);
        CaptureRequest.Key<Long> expInt = rk("samsung.android.sensor.exposureTimeInternal", Long.class);
        CaptureRequest.Key<Integer> isoInt = rk("samsung.android.sensor.sensitivityInternal", Integer.class);
        CaptureRequest.Key<Integer> metering = rk("samsung.android.control.meteringMode", Integer.class);

        t("base", b -> {});
        // --- standard manual exposure ---
        t("std_exp_1ms_iso400", b -> manual(b, 1_000_000L, 400));
        t("std_exp_30ms_iso400", b -> manual(b, 30_000_000L, 400));
        t("std_exp_10ms_iso100", b -> manual(b, 10_000_000L, 100));
        t("std_exp_10ms_iso1600", b -> manual(b, 10_000_000L, 1600));
        // --- samsung vendor exposure ---
        t("ven_exp_1ms_iso400", b -> { b.set(CaptureRequest.CONTROL_AE_MODE, 0); b.set(expInt, 1_000_000L); b.set(isoInt, 400); });
        t("ven_exp_30ms_iso400", b -> { b.set(CaptureRequest.CONTROL_AE_MODE, 0); b.set(expInt, 30_000_000L); b.set(isoInt, 400); });
        t("base_again", b -> {});
        // --- focus ---
        t("std_focus_inf", b -> { b.set(CaptureRequest.CONTROL_AF_MODE, 0); b.set(CaptureRequest.LENS_FOCUS_DISTANCE, 0f); });
        t("std_focus_10cm", b -> { b.set(CaptureRequest.CONTROL_AF_MODE, 0); b.set(CaptureRequest.LENS_FOCUS_DISTANCE, 10f); });
        t("ven_lenspos_0", b -> { b.set(CaptureRequest.CONTROL_AF_MODE, 0); b.set(lensPos, 0); });
        t("ven_lenspos_512", b -> { b.set(CaptureRequest.CONTROL_AF_MODE, 0); b.set(lensPos, 512); });
        t("ven_lenspos_1023", b -> { b.set(CaptureRequest.CONTROL_AF_MODE, 0); b.set(lensPos, 1023); });
        // --- white balance ---
        t("std_gains_red", b -> { b.set(CaptureRequest.CONTROL_AWB_MODE, 0);
            b.set(CaptureRequest.COLOR_CORRECTION_MODE, CaptureRequest.COLOR_CORRECTION_MODE_TRANSFORM_MATRIX);
            b.set(CaptureRequest.COLOR_CORRECTION_GAINS, new RggbChannelVector(3f, 1f, 1f, 1f));
            b.set(CaptureRequest.COLOR_CORRECTION_TRANSFORM, new ColorSpaceTransform(new int[]{1,1,0,1,0,1, 0,1,1,1,0,1, 0,1,0,1,1,1})); });
        t("std_gains_blue", b -> { b.set(CaptureRequest.CONTROL_AWB_MODE, 0);
            b.set(CaptureRequest.COLOR_CORRECTION_MODE, CaptureRequest.COLOR_CORRECTION_MODE_TRANSFORM_MATRIX);
            b.set(CaptureRequest.COLOR_CORRECTION_GAINS, new RggbChannelVector(1f, 1f, 1f, 3f));
            b.set(CaptureRequest.COLOR_CORRECTION_TRANSFORM, new ColorSpaceTransform(new int[]{1,1,0,1,0,1, 0,1,1,1,0,1, 0,1,0,1,1,1})); });
        t("ven_kelvin_2500_awbOff", b -> { b.set(CaptureRequest.CONTROL_AWB_MODE, 0); b.set(kelvin, 2500); });
        t("ven_kelvin_9000_awbOff", b -> { b.set(CaptureRequest.CONTROL_AWB_MODE, 0); b.set(kelvin, 9000); });
        t("ven_kelvin_2500_awbAuto", b -> b.set(kelvin, 2500));
        t("ven_kelvin_9000_awbAuto", b -> b.set(kelvin, 9000));
        t("std_awb_incandescent", b -> b.set(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_INCANDESCENT));
        t("std_awb_daylight", b -> b.set(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_DAYLIGHT));
        // --- tone curve (the real "LOG" hope) ---
        t("std_tonemap_linear", b -> { b.set(CaptureRequest.TONEMAP_MODE, CaptureRequest.TONEMAP_MODE_CONTRAST_CURVE);
            float[] c = {0f, 0f, 1f, 1f}; b.set(CaptureRequest.TONEMAP_CURVE, new TonemapCurve(c, c, c)); });
        t("std_tonemap_flat", b -> { b.set(CaptureRequest.TONEMAP_MODE, CaptureRequest.TONEMAP_MODE_CONTRAST_CURVE);
            float[] c = {0f, 0.4f, 1f, 0.6f}; b.set(CaptureRequest.TONEMAP_CURVE, new TonemapCurve(c, c, c)); });
        t("std_tonemap_gamma1", b -> { b.set(CaptureRequest.TONEMAP_MODE, CaptureRequest.TONEMAP_MODE_GAMMA_VALUE); b.set(CaptureRequest.TONEMAP_GAMMA, 1f); });
        t("std_tonemap_hq", b -> b.set(CaptureRequest.TONEMAP_MODE, CaptureRequest.TONEMAP_MODE_HIGH_QUALITY));
        // --- sharpening / noise ---
        t("std_edge_off", b -> b.set(CaptureRequest.EDGE_MODE, CaptureRequest.EDGE_MODE_OFF));
        t("std_edge_hq", b -> b.set(CaptureRequest.EDGE_MODE, CaptureRequest.EDGE_MODE_HIGH_QUALITY));
        t("std_nr_off", b -> b.set(CaptureRequest.NOISE_REDUCTION_MODE, CaptureRequest.NOISE_REDUCTION_MODE_OFF));
        t("std_nr_hq", b -> b.set(CaptureRequest.NOISE_REDUCTION_MODE, CaptureRequest.NOISE_REDUCTION_MODE_HIGH_QUALITY));
        // --- exposure comp / lock (officially supported, sanity check) ---
        t("std_aecomp_-2ev", b -> b.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, -20));
        t("std_aecomp_+2ev", b -> b.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, 20));
        t("ven_metering_0", b -> b.set(metering, 0));
        t("ven_metering_2", b -> b.set(metering, 2));
        t("base_end", b -> {});
    }
}
