package com.tunelab.musictag;

import android.content.Context;
import android.net.Uri;

import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;

/**
 * 批量标签写入：读取原文件 → 覆盖指定字段（留空的字段保持不变）→ 写回同一 Uri。
 * 仅处理 MP3（ID3v2）与 FLAC；WAV 等格式标签只读，会记为失败。
 */
public final class BatchTag {

    /**
     * 批量应用。
     *
     * @return [成功首数, 失败首数]
     */
    public static int[] apply(Context c, List<String> uris,
                              String title, String artist, String album,
                              String year, String track) {
        int ok = 0, fail = 0;
        for (String u : uris) {
            try {
                applyOne(c, Uri.parse(u), title, artist, album, year, track);
                ok++;
            } catch (Exception e) {
                fail++;
            }
        }
        return new int[]{ok, fail};
    }

    /** 对单个文件写入指定字段（留空字段保持不变）；批量编辑逐首回写时复用。 */
    public static void applyOne(Context c, Uri uri,
                                 String title, String artist, String album,
                                 String year, String track) throws Exception {
        InputStream in = c.getContentResolver().openInputStream(uri);
        if (in == null) throw new java.io.IOException("读不到文件");
        byte[] data = Util.readAll(in);
        in.close();

        // M4A / Ogg / WAV 等容器标签只读，不能按 ID3 改写，直接记为失败，避免破坏原文件。
        if (Mp4Tag.looksLikeMp4(data) || OggTag.looksLikeOgg(data) || Id3Tag.looksLikeWav(data)) {
            throw new java.io.IOException("该格式标签只读");
        }

        boolean flac = FlacTag.looksLikeFlac(data) || Id3Tag.looksLikeFlac(data);
        byte[] out;
        if (flac) {
            FlacTag f = FlacTag.parse(data);
            if (!blank(title)) f.title = title.trim();
            if (!blank(artist)) f.artist = artist.trim();
            if (!blank(album)) f.album = album.trim();
            if (!blank(year)) f.year = year.trim();
            if (!blank(track)) f.track = track.trim();
            out = f.write(data);
        } else {
            Id3Tag t = Id3Tag.parse(data);
            if (!blank(title)) t.title = title.trim();
            if (!blank(artist)) t.artist = artist.trim();
            if (!blank(album)) t.album = album.trim();
            if (!blank(year)) t.year = year.trim();
            if (!blank(track)) t.track = track.trim();
            byte[] tag = t.build();
            int off = Math.max(0, Math.min(t.audioOffset, data.length));
            byte[] rest = new byte[data.length - off];
            System.arraycopy(data, off, rest, 0, rest.length);
            out = new byte[tag.length + rest.length];
            System.arraycopy(tag, 0, out, 0, tag.length);
            System.arraycopy(rest, 0, out, tag.length, rest.length);
        }

        OutputStream os = null;
        try {
            os = c.getContentResolver().openOutputStream(uri, "rwt");
        } catch (Exception e) {
            os = null;
        }
        if (os == null) os = c.getContentResolver().openOutputStream(uri, "wt");
        if (os == null) throw new java.io.IOException("没有写入权限");
        os.write(out);
        os.flush();
        os.close();
    }

    private static boolean blank(String s) {
        return s == null || s.trim().isEmpty();
    }

    private BatchTag() {
    }
}
