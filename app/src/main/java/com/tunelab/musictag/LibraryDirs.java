package com.tunelab.musictag;

import android.content.Context;
import android.net.Uri;
import android.os.Environment;
import android.provider.DocumentsContract;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * 「音乐库文件夹」偏好：把用户在 SAF 选择器里挑中的目录解析成本地路径，
 * 判断某个文件是否落在允许范围内。未添加文件夹时，视为不限制（扫描全部）。
 */
public final class LibraryDirs {

    private LibraryDirs() {}

    /** 解析出的本地目录列表；解析失败的目录会被丢弃。 */
    public static List<File> roots(Context ctx) {
        List<File> out = new ArrayList<File>();
        String raw = Util.prefs(ctx).getString("lib_dirs", "");
        if (raw == null) raw = "";
        for (String token : raw.split(",")) {
            token = token == null ? "" : token.trim();
            if (token.isEmpty()) continue;
            File f = resolveTree(token);
            if (f != null && f.isDirectory()) out.add(f);
        }
        return out;
    }

    /** 是否启用了文件夹限制：true 表示只列所选目录里的音频。 */
    public static boolean restricted(Context ctx) {
        return !roots(ctx).isEmpty();
    }

    public static boolean accept(Context ctx, File f) {
        List<File> list = roots(ctx);
        if (list.isEmpty()) return true;
        return acceptPath(list, f.getAbsolutePath());
    }

    public static boolean acceptPath(Context ctx, String absPath) {
        List<File> list = roots(ctx);
        if (list.isEmpty()) return true;
        return acceptPath(list, absPath);
    }

    private static boolean acceptPath(List<File> roots, String absPath) {
        if (absPath == null || absPath.isEmpty()) return false;
        for (File r : roots) {
            String rp = r.getAbsolutePath();
            if (absPath.equals(rp) || absPath.startsWith(rp + File.separator)) return true;
        }
        return false;
    }

    /** 把 SAF tree Uri 解析为本地目录；内部存储 primary 对应公共目录，其余按卷名挂到 /storage 下。 */
    private static File resolveTree(String token) {
        try {
            Uri tree = Uri.parse(token);
            String docId = DocumentsContract.getTreeDocumentId(tree);
            int colon = docId.indexOf(':');
            if (colon < 0) return null;
            String vol = docId.substring(0, colon);
            String rel = docId.substring(colon + 1);
            File base;
            if ("primary".equalsIgnoreCase(vol) || "emulated".equalsIgnoreCase(vol)) {
                base = Environment.getExternalStorageDirectory();
            } else {
                base = new File("/storage/" + vol);
            }
            return new File(base, rel);
        } catch (Exception e) {
            return null;
        }
    }
}
