package com.tunelab.musictag;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * MP4 / M4A / AAC 里的音频 → MP3。
 *
 * 解码走系统 AAC 解码器；编码尝试使用系统自带的 MP3 编码器（audio/mpeg）。
 * 若设备没有 MP3 编码器，会明确返回提示，不产出损坏文件。
 */
public class Mp4ToMp3 {

    public interface Progress {
        void onProgress(int percent, String note);
    }

    private static final int BITRATE = 192000;

    /** 当前设备是否存在可用于指定采样率/声道的 MP3 编码器。 */
    public static boolean encoderAvailable(int sampleRate, int channels) {
        try {
            int sr = sampleRate > 0 ? sampleRate : 44100;
            int ch = channels > 0 ? channels : 2;
            MediaFormat f = MediaFormat.createAudioFormat("audio/mpeg", sr, ch);
            f.setInteger(MediaFormat.KEY_BIT_RATE, BITRATE);
            MediaCodecList list = new MediaCodecList(0);
            return list.findEncoderForFormat(f) != null;
        } catch (Exception e) {
            return false;
        }
    }

    /** 生成输出文件：优先放在源文件旁边，放不了就放 Music 目录。 */
    public static File targetFor(Context ctx, Uri uri) {
        String name = Util.queryName(ctx, uri);
        String base = name;
        int dot = base.lastIndexOf('.');
        if (dot > 0) base = base.substring(0, dot);
        if (base.isEmpty()) base = "转换结果";

        File dir = null;
        String path = Mp4ToFlacPath(ctx, uri);
        if (path != null) {
            File src = new File(path);
            dir = src.getParentFile();
        }
        if (dir == null || !dir.isDirectory() || !dir.canWrite()) {
            dir = new File(android.os.Environment.getExternalStoragePublicDirectory(
                    android.os.Environment.DIRECTORY_MUSIC), "");
            dir.mkdirs();
        }
        File f = new File(dir, base + ".mp3");
        int i = 1;
        while (f.exists() && i < 500) {
            f = new File(dir, base + " (" + i + ").mp3");
            i++;
        }
        return f;
    }

    private static String Mp4ToFlacPath(Context ctx, Uri uri) {
        android.database.Cursor c = null;
        try {
            c = ctx.getContentResolver().query(uri,
                    new String[]{android.provider.MediaStore.MediaColumns.DATA}, null, null, null);
            if (c != null && c.moveToFirst() && !c.isNull(0)) return c.getString(0);
        } catch (Exception ignored) {
        } finally {
            if (c != null) c.close();
        }
        if ("file".equals(uri.getScheme())) return uri.getPath();
        return null;
    }

    /**
     * 真正开始转。成功返回 null，失败返回给用户看的错误文案。
     */
    public static String convert(Context ctx, Uri uri, File outputFile,
                                 Progress p, AtomicBoolean cancel) {
        MediaExtractor ex = new MediaExtractor();
        MediaCodec dec = null;
        MediaCodec enc = null;
        BufferedOutputStream bos = null;
        boolean ok = false;
        try {
            ex.setDataSource(ctx, uri, null);
            int track = -1;
            MediaFormat fmt = null;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                MediaFormat f = ex.getTrackFormat(i);
                String mime = f.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    track = i;
                    fmt = f;
                    break;
                }
            }
            if (track < 0 || fmt == null) return "这个文件里没有音频轨道";

            ex.selectTrack(track);
            String mime = fmt.getString(MediaFormat.KEY_MIME);
            int srcSr = fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)
                    ? fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) : 44100;
            int srcCh = fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)
                    ? fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) : 2;
            long durUs = fmt.containsKey(MediaFormat.KEY_DURATION)
                    ? fmt.getLong(MediaFormat.KEY_DURATION) : 0;

            if (!Mp4ToFlac.isAacMime(mime)) {
                return "这个文件是 " + Mp4ToFlac.friendlyCodec(mime)
                        + " 编码，本应用只支持 AAC 音频转 MP3";
            }

            MediaFormat encFmt = MediaFormat.createAudioFormat("audio/mpeg", srcSr, srcCh);
            encFmt.setInteger(MediaFormat.KEY_BIT_RATE, BITRATE);
            encFmt.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384);
            MediaCodecList list = new MediaCodecList(0);
            String codecName = list.findEncoderForFormat(encFmt);
            if (codecName == null) {
                return "当前设备没有可用的 MP3 编码器，无法输出 MP3";
            }
            enc = MediaCodec.createByCodecName(codecName);
            enc.configure(encFmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            enc.start();

            MediaFormat decFmt = MediaFormat.createAudioFormat(mime, srcSr, srcCh);
            decFmt.setInteger(MediaFormat.KEY_PCM_ENCODING,
                    android.media.AudioFormat.ENCODING_PCM_16BIT);
            dec = MediaCodec.createDecoderByType(mime);
            dec.configure(decFmt, null, null, 0);
            dec.start();

            bos = new BufferedOutputStream(new FileOutputStream(outputFile), 256 * 1024);

            MediaCodec.BufferInfo dInfo = new MediaCodec.BufferInfo();
            MediaCodec.BufferInfo eInfo = new MediaCodec.BufferInfo();
            boolean inputDone = false;
            boolean decDone = false;
            boolean encDone = false;
            short[] pcm = new short[4096 * 2];
            long encFrames = 0;

            while (!encDone) {
                if (cancel != null && cancel.get()) return "已取消";

                if (!inputDone) {
                    int idx = dec.dequeueInputBuffer(10000);
                    if (idx >= 0) {
                        ByteBuffer in = dec.getInputBuffer(idx);
                        int n = in == null ? -1 : ex.readSampleData(in, 0);
                        if (n <= 0) {
                            dec.queueInputBuffer(idx, 0, 0, 0,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputDone = true;
                        } else {
                            dec.queueInputBuffer(idx, 0, n, ex.getSampleTime(), 0);
                            ex.advance();
                        }
                    }
                }

                if (!decDone) {
                    int oi = dec.dequeueOutputBuffer(dInfo, 10000);
                    if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) continue;
                    if (oi >= 0) {
                        ByteBuffer ob = dec.getOutputBuffer(oi);
                        if (ob != null) {
                            ob.position(dInfo.offset);
                            ob.limit(dInfo.offset + dInfo.size);
                            ob.order(ByteOrder.nativeOrder());
                            ShortBuffer sb = ob.asShortBuffer();
                            int frames = sb.remaining() / Math.max(1, srcCh);
                            if (pcm.length < frames * srcCh) pcm = new short[frames * srcCh];
                            for (int i = 0; i < frames; i++) {
                                for (int c = 0; c < srcCh; c++) {
                                    pcm[i * srcCh + c] = sb.get(i * srcCh + c);
                                }
                            }
                            if (frames > 0) {
                                long ptsUs = encFrames * 1_000_000L / Math.max(1, srcSr);
                                feedEncoder(enc, pcm, frames * srcCh, ptsUs);
                                encFrames += frames;
                            }
                        }
                        dec.releaseOutputBuffer(oi, false);
                        if ((dInfo.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) decDone = true;
                    }
                }

                if (decDone) {
                    int idx = enc.dequeueInputBuffer(10000);
                    if (idx >= 0) {
                        enc.queueInputBuffer(idx, 0, 0, 0,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                    }
                }

                int eo = enc.dequeueOutputBuffer(eInfo, 10000);
                if (eo >= 0) {
                    ByteBuffer eb = enc.getOutputBuffer(eo);
                    if (eb != null) {
                        eb.position(eInfo.offset);
                        eb.limit(eInfo.offset + eInfo.size);
                        byte[] chunk = new byte[eInfo.size];
                        eb.get(chunk);
                        bos.write(chunk);
                    }
                    enc.releaseOutputBuffer(eo, false);
                    if ((eInfo.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) encDone = true;
                }

                if (durUs > 0 && p != null) {
                    int pct = (int) Math.min(99, encFrames * 1_000_000L / Math.max(1, srcSr) * 100 / durUs);
                    p.onProgress(pct, "正在转换… " + pct + "%");
                }
            }

            if (encFrames == 0) return "没解出音频数据";
            bos.flush();
            bos.close();
            bos = null;
            ok = true;
            if (p != null) p.onProgress(100, "完成");
            return null;
        } catch (Exception e) {
            try {
                Crash.save(ctx, e);
            } catch (Exception ignored) {
            }
            String msg = e.getMessage();
            return "转换失败：" + e.getClass().getSimpleName()
                    + (msg == null || msg.isEmpty() ? "" : "（" + msg + "）");
        } finally {
            if (dec != null) {
                try { dec.stop(); } catch (Exception ignored) { }
                try { dec.release(); } catch (Exception ignored) { }
            }
            if (enc != null) {
                try { enc.stop(); } catch (Exception ignored) { }
                try { enc.release(); } catch (Exception ignored) { }
            }
            try { ex.release(); } catch (Exception ignored) { }
            if (bos != null) {
                try { bos.close(); } catch (Exception ignored) { }
            }
            if (!ok) {
                try { outputFile.delete(); } catch (Exception ignored) { }
            }
        }
    }

    private static void feedEncoder(MediaCodec enc, short[] pcm, int samples, long ptsUs) {
        int idx = enc.dequeueInputBuffer(10000);
        if (idx < 0) return;
        ByteBuffer in = enc.getInputBuffer(idx);
        if (in == null) return;
        in.clear();
        in.order(ByteOrder.nativeOrder());
        ShortBuffer sb = in.asShortBuffer();
        sb.put(pcm, 0, samples);
        enc.queueInputBuffer(idx, 0, samples * 2, ptsUs, 0);
    }

    private Mp4ToMp3() {
    }
}
