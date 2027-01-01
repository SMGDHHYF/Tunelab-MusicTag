package com.tunelab.musictag

import android.app.Activity
import android.app.PendingIntent
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.navigationevent.compose.rememberNavigationEventDispatcherOwner
import io.github.suqi8.coui.kmp.basic.Button
import io.github.suqi8.coui.kmp.basic.ButtonDefaults
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.IconButton
import io.github.suqi8.coui.kmp.basic.Scaffold
import io.github.suqi8.coui.kmp.basic.Slider
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.basic.TextField
import io.github.suqi8.coui.kmp.basic.TextFieldMode
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.Delete
import io.github.suqi8.coui.kmp.icon.extended.Download
import io.github.suqi8.coui.kmp.icon.extended.Import
import io.github.suqi8.coui.kmp.icon.extended.Music
import io.github.suqi8.coui.kmp.icon.extended.Notes
import io.github.suqi8.coui.kmp.icon.extended.Pause
import io.github.suqi8.coui.kmp.icon.extended.Play
import io.github.suqi8.coui.kmp.icon.extended.Search
import io.github.suqi8.coui.kmp.layout.DialogButtonBar
import io.github.suqi8.coui.kmp.layout.DialogButtonBarAction
import io.github.suqi8.coui.kmp.theme.COUITheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import com.tunelab.musictag.plugin.PluginStore

/** 标签编辑器：MP3 / FLAC 标签、封面、内嵌歌词与逐句时间轴（Compose + COUI，结构对齐旧版）。 */
class EditorActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val act = intent.action.orEmpty()
        // 外部编辑接入：别的播放器/文件管理器把音频丢过来，编辑完把结果还回去
        val external = act == ACTION_EDIT_TAG ||
                act == Intent.ACTION_EDIT ||
                act == Intent.ACTION_VIEW ||
                act == Intent.ACTION_SEND

        var data = intent.data
        if (data == null && act == Intent.ACTION_SEND) {
            @Suppress("DEPRECATION")
            data = intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri
        }
        if (data == null) {
            Toast.makeText(this, "没有收到文件", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        val n = intent.getStringExtra("name")
        val name = if (n.isNullOrEmpty()) (data.lastPathSegment ?: "未命名.mp3") else n
        setContent {
            val owner = rememberNavigationEventDispatcherOwner(parent = null)
            CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides owner) {
                val controller = rememberAppThemeController()
                COUITheme(controller = controller) {
                    EditorScreen(uri = data, displayName = name, externalEdit = external)
                }
            }
        }
    }

    companion object {
        // 外部播放器调起编辑页用的 action，配合 setDataAndType(uri, "audio 类型") 与读写授权。
        const val ACTION_EDIT_TAG = "com.tunelab.musictag.action.EDIT_TAG"
    }
}

@Composable
private fun EditorScreen(uri: Uri, displayName: String, externalEdit: Boolean = false) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()

    var title by remember { mutableStateOf("") }
    var artist by remember { mutableStateOf("") }
    var album by remember { mutableStateOf("") }
    var albumArtist by remember { mutableStateOf("") }
    var track by remember { mutableStateOf("") }
    var disc by remember { mutableStateOf("") }
    var year by remember { mutableStateOf("") }
    var genre by remember { mutableStateOf("") }
    var comment by remember { mutableStateOf("") }
    var lyrics by remember { mutableStateOf(TextFieldValue("")) }

    var fileMeta by remember { mutableStateOf("") }
    var coverBmp by remember { mutableStateOf<Bitmap?>(null) }
    var tagCover by remember { mutableStateOf<ByteArray?>(null) }
    var tagCoverMime by remember { mutableStateOf("image/jpeg") }
    var audioOffset by remember { mutableStateOf(0) }

    var bytes by remember { mutableStateOf<ByteArray?>(null) }
    var isMp3 by remember { mutableStateOf(false) }
    var isFlac by remember { mutableStateOf(false) }
    var isWav by remember { mutableStateOf(false) }
    var isMp4 by remember { mutableStateOf(false) }
    var isOgg by remember { mutableStateOf(false) }

    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var prepared by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    var seekF by remember { mutableStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    var timeText by remember { mutableStateOf("--:-- / --:--") }

    var currentName by remember { mutableStateOf(displayName) }

    var showUnsupported by remember { mutableStateOf(false) }
    var showCoverPicker by remember { mutableStateOf(false) }
    var replaceLyric by remember { mutableStateOf<String?>(null) }
    var writeError by remember { mutableStateOf<WriteError?>(null) }
    var pendingWriteTarget by remember { mutableStateOf<Uri?>(null) }

    fun toast(s: String) = Toast.makeText(ctx, s, Toast.LENGTH_SHORT).show()

    /** 历史记录里可能是 file:// 路径：ContentResolver 读不到时回退文件流，避免历史打不开。 */
    fun openReadable(u: Uri): java.io.InputStream? {
        return try {
            ctx.contentResolver.openInputStream(u)
        } catch (_: Exception) { null } ?: if (u.scheme == "file") {
            try { java.io.FileInputStream(u.path) } catch (_: Exception) { null }
        } else null
    }

    fun stats(): String {
        val lines = LrcUtil.countTimestamps(lyrics.text)
        val words = LrcUtil.countWordLines(lyrics.text)
        return if (words > 0) "$lines 行时间轴 · $words 句逐字" else "$lines 行时间轴"
    }

    fun writable(): Boolean {
        if (isMp3 || isFlac || isMp4) return true
        val b = bytes ?: return false
        return FlacTag.looksLikeFlac(b) || Id3Tag.looksLikeMp3(b) || Mp4Tag.looksLikeMp4(b)
    }

    fun releasePlayer() {
        prepared = false
        playing = false
        player?.let { try { it.release() } catch (_: Exception) { } }
        player = null
    }

    fun preparePlayer() {
        releasePlayer()
        try {
            val mp = MediaPlayer()
            mp.setDataSource(ctx, uri)
            mp.setOnPreparedListener {
                prepared = true
                timeText = LrcUtil.formatTime(it.duration.toLong())
            }
            mp.setOnCompletionListener {
                playing = false
                seekF = 0f
            }
            mp.setOnErrorListener { _, _, _ ->
                prepared = false
                toast("这个文件无法播放，但仍可编辑标签")
                true
            }
            mp.prepareAsync()
            player = mp
        } catch (_: Exception) {
            prepared = false
        }
    }

    fun currentPosition(): Int {
        val p = player
        return if (p != null && prepared) {
            try { p.currentPosition } catch (_: Exception) { 0 }
        } else 0
    }

    fun togglePlay() {
        val p = player
        if (p == null) { preparePlayer(); return }
        if (!prepared) { toast("正在准备播放…"); return }
        try {
            if (p.isPlaying) {
                p.pause(); playing = false
            } else {
                p.start(); playing = true
            }
        } catch (_: Exception) { toast("播放失败") }
    }

    fun load() {
        scope.launch(Dispatchers.IO) {
            try {
                val size = Util.querySize(ctx, uri)
                val input = openReadable(uri) ?: throw IOException("no stream")
                val data = Util.readAll(input)
                input.close()
                val flac = FlacTag.looksLikeFlac(data) || Id3Tag.looksLikeFlac(data)
                val ogg = !flac && OggTag.looksLikeOgg(data)
                val mp3 = !flac && !ogg && Id3Tag.looksLikeMp3(data)
                val wav = !flac && !ogg && !mp3 && Id3Tag.looksLikeWav(data)
                val mp4 = !flac && !ogg && !mp3 && Mp4Tag.looksLikeMp4(data)
                val t = when {
                    flac -> fromFlac(data)
                    ogg -> fromOgg(data)
                    else -> Id3Tag.parse(data)
                }
                if (mp4) {
                    t.lyrics = Mp4Tag.readLyrics(data)
                    if (t.title.isNullOrEmpty()) t.title = Mp4Tag.readTitle(data)
                    if (t.artist.isNullOrEmpty()) t.artist = Mp4Tag.readArtist(data)
                    if (t.album.isNullOrEmpty()) t.album = Mp4Tag.readAlbum(data)
                }
                val sz = if (size > 0) size else data.size.toLong()
                withContext(Dispatchers.Main) {
                    bytes = data
                    isFlac = flac
                    isMp3 = mp3
                    isWav = wav
                    isMp4 = mp4
                    isOgg = ogg
                    audioOffset = t.audioOffset
                    title = t.title
                    artist = t.artist
                    album = t.album
                    albumArtist = t.albumArtist
                    track = t.track
                    disc = t.disc
                    year = t.year
                    genre = t.genre
                    comment = t.comment
                    lyrics = TextFieldValue(t.lyrics)
                    tagCover = t.cover
                    tagCoverMime = t.coverMime
                    coverBmp = decodeCover(t.cover)
                    val fmt = if (flac) "FLAC" else if (ogg) "Opus/Ogg" else if (mp3) "MP3" else if (wav) "WAV" else if (mp4) "M4A" else "音频"
                    fileMeta = fmt + " · " + Util.humanSize(sz) +
                        (if (flac) " · Vorbis 可写" else if (mp3) " · ID3v2 可写" else if (mp4) " · iTunes 可写" else " · 标签只读")
                    preparePlayer()
                }
            } catch (t: Throwable) {
                withContext(Dispatchers.Main) { toast("读取失败：" + t.javaClass.simpleName) }
            }
        }
    }

    fun buildFile(): ByteArray {
        val b = bytes ?: throw IOException("文件还没读好")
        if (isMp4) {
            return Mp4Tag.writeLyrics(b, lyrics.text) ?: throw IOException("M4A 标签结构不完整")
        }
        if (isFlac) {
            val f = FlacTag()
            f.title = title.trim()
            f.artist = artist.trim()
            f.albumArtist = albumArtist.trim()
            f.album = album.trim()
            f.track = track.trim()
            f.disc = disc.trim()
            f.year = year.trim()
            f.genre = genre.trim()
            f.comment = comment.trim()
            f.lyrics = lyrics.text
            f.cover = tagCover
            f.coverMime = tagCoverMime
            coverBmp?.let { f.coverW = it.width; f.coverH = it.height }
            return f.write(b)
        }
        val t = Id3Tag()
        t.title = title.trim()
        t.artist = artist.trim()
        t.album = album.trim()
        t.albumArtist = albumArtist.trim()
        t.track = track.trim()
        t.disc = disc.trim()
        t.year = year.trim()
        t.genre = genre.trim()
        t.comment = comment.trim()
        t.lyrics = lyrics.text
        t.cover = tagCover
        t.coverMime = tagCoverMime
        t.audioOffset = audioOffset
        val tagBytes = t.build()
        val off = audioOffset.coerceIn(0, b.size)
        val rest = b.copyOfRange(off, b.size)
        val out = ByteArray(tagBytes.size + rest.size)
        System.arraycopy(tagBytes, 0, out, 0, tagBytes.size)
        System.arraycopy(rest, 0, out, tagBytes.size, rest.size)
        return out
    }

    fun writeTo(target: Uri?, switchTarget: Boolean) {
        if (!writable() || bytes == null) {
            toast("这个格式不能写标签")
            return
        }
        val t = target ?: run { toast("没有保存位置"); return }
        val out = try {
            buildFile()
        } catch (e: Exception) {
            toast("生成标签失败：" + e.javaClass.simpleName)
            return
        }
        toast("正在写入…")
        scope.launch(Dispatchers.IO) {
            var err: String? = null
            try {
                var os: java.io.OutputStream? = try {
                    ctx.contentResolver.openOutputStream(t, "rwt")
                } catch (_: Exception) { null }
                if (os == null) os = ctx.contentResolver.openOutputStream(t, "wt")
                if (os == null) throw IOException("no stream")
                os.write(out)
                os.flush()
                os.close()
            } catch (e: Exception) {
                err = e.javaClass.simpleName
            }
            val e2 = err
            withContext(Dispatchers.Main) {
                if (e2 == null) {
                    bytes = out
                    if (externalEdit) {
                        // 外部编辑：写完就把原始 URI 作为结果还回去
                        (ctx as? Activity)?.setResult(Activity.RESULT_OK, Intent().setData(uri))
                        (ctx as? Activity)?.finish()
                        return@withContext
                    }
                    RecentStore.add(ctx, uri.toString(), currentName, 0)
                    val tag = if (isFlac) fromFlac(out) else Id3Tag.parse(out)
                    audioOffset = tag.audioOffset
                    if (isMp4) lyrics = TextFieldValue(Mp4Tag.readLyrics(out))
                    if (switchTarget) {
                        currentName = Util.queryName(ctx, t)
                    }
                    releasePlayer()
                    preparePlayer()
                    toast("已保存 · " + Util.humanSize(out.size.toLong()))
                } else {
                    val mediaUri = t.scheme == "content" && t.authority?.startsWith("media") == true
                    writeError = WriteError(e2, mediaUri, t)
                }
            }
        }
    }


    fun applyOnline(data: Intent) {
        val field = data.getStringExtra("field").orEmpty()
        fun want(name: String) = field.isEmpty() || field == "all" || field == name
        val tTitle = data.getStringExtra("title")
        val tArtist = data.getStringExtra("artist")
        val tAlbum = data.getStringExtra("album")
        val tYear = data.getStringExtra("year")
        val tTrack = data.getStringExtra("track")
        val lyric = data.getStringExtra("lyric")
        val scrolling = data.getBooleanExtra("scrolling", false)
        val wordLines = data.getIntExtra("wordLines", 0)
        val cov = data.getByteArrayExtra("cover")
        val wordNote = if (scrolling && wordLines > 0) "（逐字滚动 $wordLines 句）" else ""

        if (want("title") && !tTitle.isNullOrEmpty()) title = tTitle
        if (want("artist") && !tArtist.isNullOrEmpty()) artist = tArtist
        if (want("album") && !tAlbum.isNullOrEmpty()) album = tAlbum
        if (want("year") && !tYear.isNullOrEmpty()) year = tYear
        if (want("track") && !tTrack.isNullOrEmpty()) track = tTrack

        if (want("cover") && cov != null && cov.isNotEmpty()) {
            decodeCover(cov)?.let {
                coverBmp = it
                tagCover = cov
                tagCoverMime = "image/jpeg"
            }
        }

        if (want("lyric")) {
            val lyr = lyric?.trim() ?: ""
            val cur = lyrics.text.trim()
            if (lyr.isEmpty()) {
                toast(if (field == "lyric") "这首没有可填的歌词" else "标签已填入（这首没有歌词）")
            } else if (cur.isEmpty() || cur == lyr) {
                lyrics = TextFieldValue(LrcUtil.tidy(lyr))
                toast("歌词已填入$wordNote，确认后保存")
            } else {
                replaceLyric = lyr
            }
        } else {
            toast("已填入对应信息，确认后保存")
        }
    }

    // 各类文件选择 / 在线匹配 / 时间轴启动器
    val coverLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u == null) return@rememberLauncherForActivityResult
        scope.launch(Dispatchers.IO) {
            try {
                val input = ctx.contentResolver.openInputStream(u) ?: throw IOException("no stream")
                val raw = Util.readAll(input)
                input.close()
                val b = decodeCover(raw)
                val scaled = b?.let { scaleDown(it, 800) }
                if (scaled == null) {
                    withContext(Dispatchers.Main) { toast("这张图片读不出来") }
                    return@launch
                }
                val bo = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, 88, bo)
                val jpg = bo.toByteArray()
                withContext(Dispatchers.Main) {
                    coverBmp = scaled
                    tagCover = jpg
                    tagCoverMime = "image/jpeg"
                    toast("封面已更新，记得保存")
                }
            } catch (_: Exception) {
                withContext(Dispatchers.Main) { toast("读取图片失败") }
            }
        }
    }

    val lrcLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u == null) return@rememberLauncherForActivityResult
        scope.launch(Dispatchers.IO) {
            try {
                val input = ctx.contentResolver.openInputStream(u) ?: throw IOException("no stream")
                val raw = Util.readAll(input)
                input.close()
                val text = Util.decodeText(raw)
                withContext(Dispatchers.Main) {
                    lyrics = TextFieldValue(LrcUtil.tidy(text))
                    toast("已导入歌词")
                }
            } catch (_: Exception) {
                withContext(Dispatchers.Main) { toast("导入失败") }
            }
        }
    }

    val exportLrcLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { u ->
        if (u == null) return@rememberLauncherForActivityResult
        scope.launch(Dispatchers.IO) {
            var ok = false
            try {
                val os = ctx.contentResolver.openOutputStream(u, "wt")
                os?.write(lyrics.text.toByteArray(Charsets.UTF_8))
                os?.flush()
                os?.close()
                ok = true
            } catch (_: Exception) { }
            withContext(Dispatchers.Main) { toast(if (ok) "歌词已导出" else "导出失败") }
        }
    }

    val saveAsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { u ->
        if (u == null) return@rememberLauncherForActivityResult
        writeTo(u, true)
    }


    val onlineLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) result.data?.let { applyOnline(it) }
    }

    val coverSearchLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val bytes = result.data?.getByteArrayExtra("cover")
            if (bytes != null && bytes.isNotEmpty()) {
                tagCover = bytes
                tagCoverMime = if (bytes.size > 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()) "image/jpeg" else "image/png"
                coverBmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                toast("封面已替换，确认后保存")
            }
        }
    }

    val timelineLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) result.data?.getStringExtra(TimelineActivity.EXTRA_RESULT)?.let {
            lyrics = TextFieldValue(LrcUtil.tidy(it))
            toast("逐句时间已带回，确认后点保存")
        }
    }

    val writeAccessLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val target = pendingWriteTarget
        pendingWriteTarget = null
        if (result.resultCode == Activity.RESULT_OK && target != null) {
            writeTo(target, false)
        } else {
            toast("没有拿到写入授权")
        }
    }

    fun requestWriteAccess(target: Uri) {
        try {
            val pi: PendingIntent = MediaStore.createWriteRequest(ctx.contentResolver, listOf(target))
            pendingWriteTarget = target
            val request = IntentSenderRequest.Builder(pi.intentSender).build()
            writeAccessLauncher.launch(request)
        } catch (_: Exception) {
            toast("这个系统不支持授权写入，请用「另存为」")
        }
    }

    fun save(saveAs: Boolean) {
        if (!writable()) {
            showUnsupported = true
            return
        }
        if (saveAs) {
            saveAsLauncher.launch(currentName)
            return
        }
        writeTo(uri, false)
    }

    fun openOnline(target: String = "all") {
        val q = title.trim().ifEmpty { Util.baseName(currentName) }
        val a = artist.trim()
        val i = Intent(ctx, OnlineActivity::class.java)
        i.putExtra("query", if (a.isEmpty()) q else "$q $a")
        i.putExtra("artist", a)
        i.putExtra("field", target)
        onlineLauncher.launch(i)
    }

    fun openCoverSearch() {
        val q = title.trim().ifEmpty { Util.baseName(currentName) }
        val a = artist.trim()
        val i = Intent(ctx, CoverSearchActivity::class.java)
        i.putExtra("query", if (a.isEmpty()) q else "$q $a")
        i.putExtra("title", title.trim())
        i.putExtra("artist", a)
        i.putExtra("album", album.trim())
        coverSearchLauncher.launch(i)
    }

    fun openTimeline() {
        val i = Intent(ctx, TimelineActivity::class.java)
        i.data = uri
        i.putExtra("name", currentName)
        i.putExtra(TimelineActivity.EXTRA_LYRICS, lyrics.text)
        timelineLauncher.launch(i)
    }

    fun scrollToLyrics() {
        scope.launch { scrollState.animateScrollTo(scrollState.maxValue) }
    }

    fun convertTags(toTraditional: Boolean) {
        fun conv(get: () -> String, set: (String) -> Unit): Boolean {
            val s = get()
            if (s.isEmpty()) return false
            val r = if (toTraditional) ZhConvert.toTraditional(s) else ZhConvert.toSimplified(s)
            if (r == s) return false
            set(r)
            return true
        }
        var changed = 0
        if (conv({ title }, { title = it })) changed++
        if (conv({ artist }, { artist = it })) changed++
        if (conv({ album }, { album = it })) changed++
        if (conv({ albumArtist }, { albumArtist = it })) changed++
        if (conv({ genre }, { genre = it })) changed++
        if (conv({ comment }, { comment = it })) changed++
        toast(if (changed == 0) "没有需要转换的文字" else if (toTraditional) "标签已转成繁体" else "标签已转成简体")
    }

    fun convertLyrics(toTraditional: Boolean) {
        val v = lyrics
        var a = v.selection.start
        var b = v.selection.end
        if (a < 0) a = 0
        if (b < 0) b = v.text.length
        if (a > b) { val t = a; a = b; b = t }
        var whole = a == 0 && b == v.text.length
        if (a == b) { a = 0; b = v.text.length; whole = true }
        val seg = v.text.substring(a, b)
        if (seg.isEmpty()) { toast("歌词是空的"); return }
        val r = if (toTraditional) ZhConvert.toTraditional(seg) else ZhConvert.toSimplified(seg)
        if (r == seg) { toast("没有需要转换的文字"); return }
        val newText = v.text.replaceRange(a, b, r)
        lyrics = TextFieldValue(newText, TextRange(a + r.length))
        toast(if (whole) if (toTraditional) "整段歌词已转成繁体" else "整段歌词已转成简体" else "选中段落已转换")
    }

    fun insertStamp() {
        val text = lyrics.text
        var pos = lyrics.selection.start
        if (pos < 0) pos = text.length
        var start = pos
        while (start > 0 && text[start - 1] != '\n') start--
        var end = pos
        while (end < text.length && text[end] != '\n') end++
        val line = text.substring(start, end)
        val clean = LrcUtil.stripTimestamps(line).trim()
        val stamp = "[" + LrcUtil.formatTime(currentPosition().toLong()) + "]"
        val newLine = if (clean.isEmpty()) stamp else stamp + clean
        val newText = text.substring(0, start) + newLine + text.substring(end)
        lyrics = TextFieldValue(newText, TextRange(start + newLine.length))
        toast("已插入 $stamp")
    }

    LaunchedEffect(Unit) { load() }

    LaunchedEffect(player) {
        while (isActive) {
            val p = player
            if (p != null && prepared && !dragging) {
                try {
                    val pos = p.currentPosition
                    val dur = p.duration
                    if (dur > 0) {
                        seekF = pos * 1000f / dur
                        timeText = LrcUtil.formatTime(pos.toLong()) + " / " + LrcUtil.formatTime(dur.toLong())
                    }
                } catch (_: Exception) { }
            }
            delay(300)
        }
    }

    DisposableEffect(Unit) {
        onDispose { releasePlayer() }
    }

    Scaffold(
        topBar = {
            CouiTopBar(
                title = currentName,
                onBack = { (ctx as? Activity)?.finish() },
                actions = {
                    Button(
                        onClick = { save(true) },
                        colors = ButtonDefaults.buttonColors(),
                        modifier = Modifier.height(36.dp)
                    ) { Text("另存为") }
                }
            )
        }
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(scrollState)
                .padding(horizontal = 20.dp, vertical = 16.dp)
        ) {

            // 封面大卡（圆角 + 入场淡入缩放动画），点封面从本地选图
            CoverCard(coverBmp, onTap = { showCoverPicker = true })

            // 文件名 + 三个圆形操作
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 14.dp)
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        currentName,
                        style = COUITheme.textStyles.bodyL,
                        maxLines = 2
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        fileMeta,
                        style = COUITheme.textStyles.bodyXS,
                        color = COUITheme.colorScheme.labelSecondary
                    )
                }
                RoundActionButton(icon = COUIIcons.Search, desc = "在线匹配", onClick = { openOnline() })
                Spacer(Modifier.size(10.dp))
                RoundActionButton(icon = COUIIcons.Notes, desc = "歌词", onClick = { scrollToLyrics() })
                Spacer(Modifier.size(10.dp))
                RoundActionButton(icon = COUIIcons.Download, desc = "保存", onClick = { save(false) })
            }

            // 封面操作 + 时间轴统计
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 12.dp)
            ) {
                ChipPill("更换封面", tint = true) { coverLauncher.launch(arrayOf("image/*")) }
                Spacer(Modifier.size(8.dp))
                ChipPill("删除封面") {
                    coverBmp = null
                    tagCover = null
                    toast("保存后生效")
                }
                Spacer(Modifier.size(8.dp))
                ChipPill("搜封面", tint = true) { openCoverSearch() }
                Spacer(Modifier.weight(1f))
                Text(stats(), style = COUITheme.textStyles.bodyXS, color = COUITheme.colorScheme.labelSecondary)
            }

            // 播放器
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 12.dp)
            ) {
                RoundPlayButton(playing = playing, onClick = { togglePlay() })
                Spacer(Modifier.size(8.dp))
                Slider(
                    value = seekF,
                    onValueChange = { v ->
                        dragging = true
                        seekF = v
                        val p = player
                        if (p != null && prepared) {
                            val dur = p.duration
                            if (dur > 0) {
                                p.seekTo((dur * v / 1000f).toInt())
                                timeText = LrcUtil.formatTime((dur * v / 1000f).toLong())
                            }
                        }
                    },
                    onValueChangeFinished = { dragging = false },
                    valueRange = 0f..1000f,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.size(8.dp))
                Text(timeText, style = COUITheme.textStyles.bodyXS, color = COUITheme.colorScheme.labelSecondary)
            }

            // 标签信息
            Spacer(Modifier.height(22.dp))
            Text("标签信息", style = COUITheme.textStyles.bodyS, color = COUITheme.colorScheme.labelSecondary)
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ChipPill("简 → 繁", tint = true) { convertTags(true) }
                    Spacer(Modifier.size(8.dp))
                    ChipPill("繁 → 简") { convertTags(false) }
                    Spacer(Modifier.weight(1f))
                    Text("转换标签文字", style = COUITheme.textStyles.bodyXS, color = COUITheme.colorScheme.labelSecondary)
                }
                TagInput(label = "标题", value = title, onChange = { title = it })
                TagInput(label = "艺术家", value = artist, onChange = { artist = it })
                TagInput(label = "专辑", value = album, onChange = { album = it })
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TagInput(label = "年份", value = year, onChange = { year = it }, hint = "1989", modifier = Modifier.weight(1f))
                    TagInput(label = "音轨号", value = track, onChange = { track = it }, hint = "10", modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TagInput(label = "碟号", value = disc, onChange = { disc = it }, hint = "1", modifier = Modifier.weight(1f))
                    TagInput(label = "流派", value = genre, onChange = { genre = it }, hint = "Pop", modifier = Modifier.weight(1f))
                }
                TagInput(label = "专辑艺术家", value = albumArtist, onChange = { albumArtist = it }, hint = "可选")
                TagInput(label = "备注", value = comment, onChange = { comment = it }, hint = "可选")
            }

            // 歌词
            Spacer(Modifier.height(22.dp))
            Text("歌词", style = COUITheme.textStyles.bodyS, color = COUITheme.colorScheme.labelSecondary)
            Spacer(Modifier.height(8.dp))
            Card {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ChipPill("搜歌词", tint = true, modifier = Modifier.weight(1f)) { openOnline("lyric") }
                        ChipPill("★ 打轴", tint = true, modifier = Modifier.weight(1f)) { insertStamp() }
                        ChipPill("导入", modifier = Modifier.weight(1f)) { lrcLauncher.launch(arrayOf("*/*")) }
                        ChipPill("导出", modifier = Modifier.weight(1f)) {
                            if (lyrics.text.isBlank()) toast("歌词是空的，先写几句吧")
                            else exportLrcLauncher.launch(Util.baseName(currentName) + ".lrc")
                        }
                        ChipPill("整理", modifier = Modifier.weight(1f)) {
                            lyrics = TextFieldValue(LrcUtil.tidy(lyrics.text))
                            toast("已整理空行")
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ChipPill("简 → 繁", modifier = Modifier.weight(1f)) { convertLyrics(true) }
                        ChipPill("繁 → 简", modifier = Modifier.weight(1f)) { convertLyrics(false) }
                    }
                    TextField(
                        value = lyrics,
                        onValueChange = { lyrics = it },
                        label = "[00:12.34]第一句歌词",
                        backgroundMode = TextFieldMode.Rectangle,
                        minLines = 8,
                        maxLines = 16,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = { openTimeline() },
                        colors = ButtonDefaults.buttonColorsPrimary(),
                        modifier = Modifier.fillMaxWidth().height(42.dp)
                    ) { Text("逐句打轴 / 滚动歌词") }
                    Text(
                        "光标停在某一行，播放到该句时点「打轴」，会插入当前时间。",
                        style = COUITheme.textStyles.bodyXS,
                        color = COUITheme.colorScheme.labelSecondaryVariant
                    )
                }
            }

            // 保存 / 另存为
            Spacer(Modifier.height(22.dp))
            Button(
                onClick = { save(false) },
                colors = ButtonDefaults.buttonColorsPrimary(),
                modifier = Modifier.fillMaxWidth().height(50.dp)
            ) { Text("保存到文件") }
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = { save(true) },
                colors = ButtonDefaults.buttonColors(),
                modifier = Modifier.fillMaxWidth().height(46.dp)
            ) { Text("另存为副本") }
            Spacer(Modifier.height(26.dp))
        }

        if (showUnsupported) {
            Dialog(onDismissRequest = { showUnsupported = false }) {
                Card {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("这个格式暂不支持写标签", style = COUITheme.textStyles.bodyL)
                        Text(
                            "当前版本支持 MP3（ID3v2）、FLAC（Vorbis Comment）和 M4A（iTunes）。" +
                                (if (isWav) "WAV 不能直接改标签，" else "这个文件的格式认不出来，") +
                                "你仍然可以把歌词单独导出成 .lrc 文件。",
                            style = COUITheme.textStyles.bodyXS,
                            color = COUITheme.colorScheme.labelSecondary
                        )
                        DialogButtonBar(
                            negative = DialogButtonBarAction(text = "知道了", onClick = { showUnsupported = false }),
                            positive = DialogButtonBarAction(
                                text = "导出歌词",
                                recommended = true,
                                onClick = {
                                    showUnsupported = false
                                    exportLrcLauncher.launch(Util.baseName(currentName) + ".lrc")
                                }
                            )
                        )
                    }
                }
            }
        }

        if (showCoverPicker) {
            Dialog(onDismissRequest = { showCoverPicker = false }) {
                Card {
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 14.dp)) {
                        // COUI 列表式弹窗：标题 + 两行可选操作，底部只留一个取消
                        Text(
                            "选择专辑封面",
                            style = COUITheme.textStyles.bodyL,
                            modifier = Modifier.padding(start = 8.dp, bottom = 6.dp)
                        )
                        Text(
                            "可以从本地图片选择，或联网按歌名找封面。",
                            style = COUITheme.textStyles.bodyXS,
                            color = COUITheme.colorScheme.labelSecondary,
                            modifier = Modifier.padding(start = 8.dp, bottom = 10.dp)
                        )
                        PickerRow(text = "本地选图") {
                            showCoverPicker = false
                            coverLauncher.launch(arrayOf("image/*"))
                        }
                        PickerRow(text = "联网找封面", accent = true) {
                            showCoverPicker = false
                            openCoverSearch()
                        }
                        PickerRow(text = "取消", muted = true) { showCoverPicker = false }
                    }
                }
            }
        }

        if (replaceLyric != null) {
            Dialog(onDismissRequest = { replaceLyric = null }) {
                Card {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("替换现有歌词？", style = COUITheme.textStyles.bodyL)
                        Text("这个文件里已经有歌词，要用在线歌词覆盖吗？",
                            style = COUITheme.textStyles.bodyXS,
                            color = COUITheme.colorScheme.labelSecondary)
                        DialogButtonBar(
                            negative = DialogButtonBarAction(text = "保留原歌词", onClick = {
                                toast("标签已填入，歌词保留原样")
                                replaceLyric = null
                            }),
                            positive = DialogButtonBarAction(
                                text = "覆盖",
                                recommended = true,
                                onClick = {
                                    replaceLyric?.let { lyrics = TextFieldValue(LrcUtil.tidy(it)) }
                                    replaceLyric = null
                                    toast("已替换为在线歌词，确认后保存")
                                }
                            )
                        )
                    }
                }
            }
        }

        writeError?.let { we ->
            Dialog(onDismissRequest = { writeError = null }) {
                Card {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("写入失败", style = COUITheme.textStyles.bodyL)
                        Text(
                            "系统返回：${we.reason}\n\n" +
                                (if (we.mediaUri) "这个文件在系统媒体库里，需要你先授权一次写入，或者另存一份到别处。"
                                 else "可能是这个文件被设为只读，或用「另存为副本」保存到其他位置。"),
                            style = COUITheme.textStyles.bodyXS,
                            color = COUITheme.colorScheme.labelSecondary
                        )
                        DialogButtonBar(
                            negative = DialogButtonBarAction(text = "取消", onClick = { writeError = null }),
                            neutral = if (we.mediaUri && Build.VERSION.SDK_INT >= 30) {
                                DialogButtonBarAction(text = "授权写入", onClick = {
                                    writeError = null
                                    we.target?.let { requestWriteAccess(it) }
                                })
                            } else null,
                            positive = DialogButtonBarAction(
                                text = "另存为",
                                recommended = true,
                                onClick = {
                                    writeError = null
                                    save(true)
                                }
                            )
                        )
                    }
                }
            }
        }

        writeError?.let { we ->
            Dialog(onDismissRequest = { writeError = null }) {
                Card {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("写入失败", style = COUITheme.textStyles.bodyL)
                        Text(
                            "系统返回：${we.reason}\n\n" +
                                (if (we.mediaUri) "这个文件在系统媒体库里，需要你先授权一次写入，或者另存一份到别处。"
                                 else "可能是这个文件被设为只读，或用「另存为副本」保存到其他位置。"),
                            style = COUITheme.textStyles.bodyXS,
                            color = COUITheme.colorScheme.labelSecondary
                        )
                        DialogButtonBar(
                            negative = DialogButtonBarAction(text = "取消", onClick = { writeError = null }),
                            neutral = if (we.mediaUri && Build.VERSION.SDK_INT >= 30) {
                                DialogButtonBarAction(text = "授权写入", onClick = {
                                    writeError = null
                                    we.target?.let { requestWriteAccess(it) }
                                })
                            } else null,
                            positive = DialogButtonBarAction(
                                text = "另存为",
                                recommended = true,
                                onClick = {
                                    writeError = null
                                    save(true)
                                }
                            )
                        )
                    }
                }
            }
        }
    }
}

/** 封面大卡：封面按正方形放大展示并圆角化，出现 / 更换时淡入并轻微缩放。 */
@Composable
private fun CoverCard(cover: Bitmap?, onTap: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth().height(300.dp).padding(12.dp)
                .clickable { onTap() },
            Alignment.Center
        ) {
            if (cover != null) {
                val progress = remember { Animatable(0f) }
                LaunchedEffect(cover) {
                    progress.snapTo(0f)
                    progress.animateTo(1f, animationSpec = tween(280, easing = FastOutSlowInEasing))
                }
                Image(
                    bitmap = cover.asImageBitmap(),
                    contentDescription = "专辑封面",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxHeight()
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .graphicsLayer {
                            alpha = progress.value
                            val s = 0.92f + 0.08f * progress.value
                            scaleX = s
                            scaleY = s
                        }
                )
            } else {
                Icon(
                    imageVector = COUIIcons.Music,
                    contentDescription = null,
                    tint = COUITheme.colorScheme.labelPrimary
                )
            }
        }
    }
}

/** 标签字段：浅底卡片，小标签在上、取值在下，字号对齐旧版。 */
@Composable
private fun TagInput(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    hint: String = "未填写",
    modifier: Modifier = Modifier
) {
    Card(modifier) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text(
                label,
                style = COUITheme.textStyles.bodyXS,
                color = COUITheme.colorScheme.labelSecondaryVariant
            )
            TextField(
                value = value,
                onValueChange = onChange,
                label = hint,
                backgroundMode = TextFieldMode.None,
                singleLine = true,
                textStyle = COUITheme.textStyles.bodyM,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/** 旧版小尺寸胶囊按钮：浅底圆角，12sp 文字，可选主色文字。 */
@Composable
private fun ChipPill(
    text: String,
    tint: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(COUITheme.colorScheme.backgroundWithCard)
            .clickable(onClick = onClick),
        Alignment.Center
    ) {
        Text(
            text,
            style = COUITheme.textStyles.bodyXS,
            color = if (tint) COUITheme.colorScheme.primary else COUITheme.colorScheme.labelPrimary,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
        )
    }
}

/** 圆形主色操作按钮。 */
@Composable
private fun RoundActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    desc: String,
    onClick: () -> Unit,
    size: Int = 44
) {
    Box(
        Modifier
            .size(size.dp)
            .clip(CircleShape)
            .background(COUITheme.colorScheme.primary)
            .clickable(onClick = onClick),
        Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = desc,
            tint = COUITheme.colorScheme.onPrimary,
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
private fun RoundPlayButton(playing: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(COUITheme.colorScheme.primary)
            .clickable(onClick = onClick),
        Alignment.Center
    ) {
        Icon(
            imageVector = if (playing) COUIIcons.Pause else COUIIcons.Play,
            contentDescription = if (playing) "暂停" else "播放",
            tint = COUITheme.colorScheme.onPrimary,
            modifier = Modifier.size(20.dp)
        )
    }
}

private data class WriteError(val reason: String, val mediaUri: Boolean, val target: Uri?)

private fun decodeCover(data: ByteArray?): Bitmap? {
    if (data == null || data.isEmpty()) return null
    return try {
        val o = BitmapFactory.Options()
        o.inJustDecodeBounds = true
        BitmapFactory.decodeByteArray(data, 0, data.size, o)
        var sample = 1
        if (o.outWidth > 0 && o.outHeight > 0) {
            while (o.outWidth / sample > 720 || o.outHeight / sample > 720) sample *= 2
        }
        val o2 = BitmapFactory.Options()
        o2.inSampleSize = sample
        BitmapFactory.decodeByteArray(data, 0, data.size, o2)
    } catch (_: Exception) { null }
}

private fun scaleDown(src: Bitmap, max: Int): Bitmap {
    val w = src.width
    val h = src.height
    if (w <= max && h <= max) return src
    val r = minOf(max.toFloat() / w, max.toFloat() / h)
    return Bitmap.createScaledBitmap(src, maxOf(1, (w * r).toInt()), maxOf(1, (h * r).toInt()), true)
}

private fun fromFlac(data: ByteArray): Id3Tag {
    val t = Id3Tag()
    val f = FlacTag.parse(data) ?: return t
    t.title = f.title
    t.artist = f.artist
    t.album = f.album
    t.track = f.track
    t.disc = f.disc
    t.year = f.year
    t.genre = f.genre
    t.comment = f.comment
    t.lyrics = f.lyrics
    if (f.cover != null) {
        t.cover = f.cover
        t.coverMime = f.coverMime
    }
    return t
}

private fun fromOgg(data: ByteArray): Id3Tag {
    val t = Id3Tag()
    val o = OggTag.parse(data) ?: return t
    t.title = o.title
    t.artist = o.artist
    t.album = o.album
    t.track = o.track
    t.disc = o.disc
    t.year = o.year
    t.genre = o.genre
    t.comment = o.comment
    t.lyrics = o.lyrics
    return t
}

@Composable
private fun PickerRow(text: String, accent: Boolean = false, muted: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text,
            style = COUITheme.textStyles.bodyM,
            color = when {
                accent -> COUITheme.colorScheme.primary
                muted -> COUITheme.colorScheme.labelSecondary
                else -> COUITheme.colorScheme.labelPrimary
            }
        )
    }
}
