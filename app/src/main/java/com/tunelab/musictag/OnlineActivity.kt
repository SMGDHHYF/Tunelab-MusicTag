package com.tunelab.musictag

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.navigationevent.compose.rememberNavigationEventDispatcherOwner
import com.tunelab.musictag.plugin.PluginManifest
import com.tunelab.musictag.plugin.PluginRunner
import com.tunelab.musictag.plugin.PluginStore
import io.github.suqi8.coui.kmp.basic.Button
import io.github.suqi8.coui.kmp.basic.ButtonDefaults
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.Scaffold
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.basic.TextField
import io.github.suqi8.coui.kmp.basic.TextFieldMode
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.Music
import io.github.suqi8.coui.kmp.theme.COUITheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.Collections

/**
 * 在线匹配：**只走插件**。
 *
 * 歌源 = 已安装且处于启用状态的插件（能力里带 searchSongs）。没装插件这里就是空的，
 * 不会再拿本体去连任何平台接口——关掉插件就应该搜不到，这是刻意的。
 */
class OnlineActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val startQuery = intent.getStringExtra("query").orEmpty()
        val artistHint = intent.getStringExtra("artist").orEmpty()
        val field = intent.getStringExtra("field").orEmpty()
        setContent {
            val owner = rememberNavigationEventDispatcherOwner(parent = null)
            CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides owner) {
                val controller = rememberAppThemeController()
                COUITheme(controller = controller) {
                    OnlineScreen(
                        startQuery = startQuery,
                        artistHint = artistHint,
                        field = field,
                        onBack = { finish() },
                        onResult = { data ->
                            setResult(Activity.RESULT_OK, data)
                            finish()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun OnlineScreen(
    startQuery: String,
    artistHint: String,
    field: String,
    onBack: () -> Unit,
    onResult: (Intent) -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var query by remember { mutableStateOf(TextFieldValue(startQuery)) }
    var plugins by remember { mutableStateOf<List<PluginManifest>>(emptyList()) }
    var pluginIndex by remember { mutableStateOf(0) }
    var status by remember { mutableStateOf("") }
    var songs by remember { mutableStateOf<List<PluginRunner.Song>>(emptyList()) }
    val thumbs = remember { mutableStateMapOf<String, Bitmap>() }
    var session by remember { mutableStateOf(0) }
    var applying by remember { mutableStateOf(false) }

    fun toast(s: String) = Toast.makeText(ctx, s, Toast.LENGTH_SHORT).show()

    /** 每次进页面都重读插件列表：插件页里装/关了，这里立刻跟着变。 */
    fun reloadPlugins() {
        plugins = runCatching {
            PluginStore.list(ctx)
                .filter { PluginStore.enabled(ctx, it.id) && it.has("searchSongs") }
                .sortedBy { it.name }
        }.getOrDefault(emptyList())
        if (pluginIndex > plugins.lastIndex) pluginIndex = 0
    }

    fun current(): PluginManifest? = plugins.getOrNull(pluginIndex)

    fun metaOf(s: PluginRunner.Song): String {
        val parts = mutableListOf<String>()
        if (s.artist.isNotEmpty()) parts.add(s.artist)
        if (s.album.isNotEmpty()) parts.add(s.album)
        if (s.year.isNotEmpty()) parts.add(s.year)
        return parts.joinToString(" · ")
    }

    fun timeOf(s: PluginRunner.Song): String {
        if (s.durationMs <= 0) return ""
        val sec = s.durationMs / 1000
        return String.format("%d:%02d", sec / 60, sec % 60)
    }

    fun baseRequest(m: PluginManifest): JSONObject {
        val o = JSONObject()
        o.put("keyword", query.text.trim())
        o.put("title", query.text.trim())
        o.put("artist", artistHint)
        o.put("album", "")
        o.put("page", 1)
        o.put("pageSize", 20)
        o.put("separator", "/")
        o.put("config", JSONObject(PluginStore.config(ctx, m.id)))
        return o
    }

    fun render(list: List<PluginRunner.Song>, my: Int) {
        if (my != session) return
        if (artistHint.isNotEmpty()) {
            val hint = artistHint.lowercase()
            Collections.sort(list) { a, b ->
                val ma = a.artist.lowercase().contains(hint)
                val mb = b.artist.lowercase().contains(hint)
                when {
                    ma == mb -> 0
                    ma -> -1
                    else -> 1
                }
            }
        }
        songs = list
        status = if (list.isEmpty()) "没有找到，换个写法试试，比如「歌名 歌手」"
        else "共 ${list.size} 条结果，点一条应用"
    }

    fun doSearch() {
        val m = current()
        if (m == null) {
            toast("还没有可用的歌源插件")
            return
        }
        if (!PluginStore.enabled(ctx, m.id)) {
            reloadPlugins()
            status = "「${m.name}」已经在插件页关掉了"
            return
        }
        val kw = query.text.trim()
        if (kw.isEmpty()) {
            toast("先输入歌名或歌手")
            return
        }
        session++
        val my = session
        status = "正在通过 ${m.name} 搜索…"
        songs = emptyList()
        scope.launch {
            val out = withContext(Dispatchers.IO) {
                runCatching { PluginRunner.parseSongs(PluginRunner.call(ctx, m, "searchSongs", baseRequest(m))) }
            }
            if (my != session) return@launch
            out.onSuccess { render(it, my) }
                .onFailure { status = "没搜到：" + friendlyError(it) }
        }
    }

    fun ensureThumb(url: String, m: PluginManifest) {
        if (url.isEmpty() || thumbs.containsKey(url)) return
        scope.launch(Dispatchers.IO) {
            runCatching {
                val bmp = decode(PluginRunner.download(ctx, url, m.id), 200)
                if (bmp != null) withContext(Dispatchers.Main) { thumbs[url] = bmp }
            }
        }
    }

    fun apply(song: PluginRunner.Song) {
        val m = current() ?: return
        if (applying) return
        if (!PluginStore.enabled(ctx, m.id)) {
            reloadPlugins()
            status = "「${m.name}」已经在插件页关掉了"
            return
        }
        applying = true
        status = "正在获取歌词和封面…"
        scope.launch {
            val lyric = withContext(Dispatchers.IO) {
                if (!m.has("getLyrics")) ""
                else runCatching {
                    val req = baseRequest(m)
                    req.put("id", song.id)
                    req.put("title", song.title)
                    req.put("artist", song.artist)
                    req.put("album", song.album)
                    req.put("duration", song.durationMs)
                    PluginRunner.parseLyrics(PluginRunner.call(ctx, m, "getLyrics", req)).lrc
                }.getOrDefault("")
            }
            // 封面单独取，失败不影响标签与歌词带回
            val cover = withContext(Dispatchers.IO) {
                runCatching {
                    var url = song.coverUrl
                    if (url.isEmpty() && m.has("searchCovers")) {
                        val req = baseRequest(m)
                        req.put("id", song.id)
                        req.put("title", song.title)
                        req.put("artist", song.artist)
                        url = PluginRunner.parseCovers(PluginRunner.call(ctx, m, "searchCovers", req))
                            .firstOrNull().orEmpty()
                    }
                    if (url.isEmpty()) null else compressCover(PluginRunner.download(ctx, url, m.id))
                }.getOrNull()
            }
            val data = Intent().apply {
                putExtra("field", field)
                putExtra("title", song.title)
                putExtra("artist", song.artist)
                putExtra("album", song.album)
                putExtra("year", song.year)
                putExtra("track", song.track)
                putExtra("lyric", lyric)
                // 插件返回的歌词如果带逐字时间（A2 / KRC 转出来的），这里要一起标出来
                val wordLines = LrcUtil.countWordLines(lyric)
                putExtra("scrolling", wordLines > 0)
                putExtra("wordLines", wordLines)
                putExtra("cover", cover)
            }
            applying = false
            onResult(data)
        }
    }

    LaunchedEffect(Unit) {
        reloadPlugins()
        if (startQuery.trim().isNotEmpty() && plugins.isNotEmpty()) doSearch()
    }

    Scaffold(
        topBar = {
            CouiTopBar(title = "在线匹配", onBack = onBack)
        }
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 20.dp, vertical = 16.dp)
        ) {
            if (plugins.isEmpty()) {
                Text(
                    "还没有能用的歌源。插件就是歌源：到「设置 → 插件」里在线订阅或导入 ZIP，装好并把开关打开，这里就会多出对应歌源。",
                    style = COUITheme.textStyles.bodyXS,
                    color = COUITheme.colorScheme.labelSecondary
                )
                Spacer(Modifier.height(12.dp))
            } else {
                // 歌源切换（每个歌源就是一个插件），插件多了横向滚动
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                ) {
                    plugins.forEachIndexed { i, p ->
                        val on = i == pluginIndex
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (on) COUITheme.colorScheme.primary.copy(alpha = 0.12f)
                                    else COUITheme.colorScheme.backgroundWithCard
                                )
                                .clickable {
                                    if (i == pluginIndex) return@clickable
                                    pluginIndex = i
                                    if (query.text.trim().isNotEmpty()) doSearch()
                                },
                            Alignment.Center
                        ) {
                            Text(
                                p.name,
                                style = COUITheme.textStyles.bodyXS,
                                color = if (on) COUITheme.colorScheme.primary
                                else COUITheme.colorScheme.labelPrimary,
                                maxLines = 1,
                                modifier = Modifier.padding(vertical = 8.dp, horizontal = 14.dp)
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Text(
                "选一个歌源，输入歌名或歌手。选中结果后会把标题、歌手、专辑、封面和歌词一起填进去。",
                style = COUITheme.textStyles.bodyXS,
                color = COUITheme.colorScheme.labelSecondary
            )

            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    label = "歌名 / 歌手",
                    backgroundMode = TextFieldMode.Rectangle,
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = { doSearch() },
                    colors = ButtonDefaults.buttonColorsPrimary()
                ) { Text("搜索") }
            }

            Spacer(Modifier.height(10.dp))
            Text(
                status,
                style = COUITheme.textStyles.bodyXS,
                color = COUITheme.colorScheme.labelSecondary
            )

            Spacer(Modifier.height(6.dp))
            LazyColumn(
                Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                itemsIndexed(songs) { _, song ->
                    val m = current()
                    OnlineRow(
                        name = song.title,
                        meta = metaOf(song),
                        time = timeOf(song),
                        thumb = thumbs[song.coverUrl],
                        onThumb = { if (m != null) ensureThumb(song.coverUrl, m) },
                        onClick = { apply(song) }
                    )
                }
            }
        }
    }
}

@Composable
private fun OnlineRow(
    name: String,
    meta: String,
    time: String,
    thumb: Bitmap?,
    onThumb: () -> Unit,
    onClick: () -> Unit
) {
    Card {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(COUITheme.colorScheme.backgroundWithCard),
                Alignment.Center
            ) {
                LaunchedEffect(name) { onThumb() }
                if (thumb != null) {
                    Image(
                        bitmap = thumb.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = COUIIcons.Music,
                        contentDescription = null,
                        tint = COUITheme.colorScheme.labelPrimary
                    )
                }
            }

            Spacer(Modifier.size(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    name,
                    style = COUITheme.textStyles.bodyM,
                    color = COUITheme.colorScheme.labelPrimary,
                    maxLines = 1
                )
                if (meta.isNotEmpty()) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        meta,
                        style = COUITheme.textStyles.bodyXS,
                        color = COUITheme.colorScheme.labelSecondary,
                        maxLines = 1
                    )
                }
            }

            if (time.isNotEmpty()) {
                Spacer(Modifier.size(8.dp))
                Text(
                    time,
                    style = COUITheme.textStyles.bodyXS,
                    color = COUITheme.colorScheme.labelSecondary
                )
            }
        }
    }
}

private fun decode(raw: ByteArray?, max: Int): Bitmap? {
    return try {
        val o = BitmapFactory.Options()
        o.inJustDecodeBounds = true
        BitmapFactory.decodeByteArray(raw, 0, raw!!.size, o)
        var sample = 1
        while (o.outWidth / sample > max * 2 || o.outHeight / sample > max * 2) sample *= 2
        val o2 = BitmapFactory.Options()
        o2.inSampleSize = sample
        BitmapFactory.decodeByteArray(raw, 0, raw.size, o2)
    } catch (_: Exception) {
        null
    }
}

private fun compressCover(raw: ByteArray?): ByteArray? {
    val bmp = decode(raw, 800) ?: return null
    var quality = 88
    var out: ByteArray? = null
    repeat(3) {
        val bo = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, quality, bo)
        out = bo.toByteArray()
        if (out!!.size <= 250 * 1024) return out
        quality -= 15
    }
    return out
}

/** 把宿主抛出来的原始异常翻译成人话，避免界面上出现 java.lang.RuntimeException: HTTP 500 这种字样 */
private fun friendlyError(t: Throwable): String {
    var raw = t.message ?: t.javaClass.simpleName
    raw = raw.replace("java.lang.RuntimeException: ", "").replace("java.lang.Exception: ", "")
    val code = Regex("HTTP (\\d{3})").find(raw)?.groupValues?.getOrNull(1)
    if (code != null) {
        return when (code) {
            "403", "412" -> "对方平台拒绝访问（HTTP $code），稍后再试或换其它歌源"
            "404" -> "对方平台没有这个接口了（HTTP 404），换其它歌源试试"
            "429" -> "请求太频繁被限流了（HTTP 429），歇一会儿再搜"
            in "500".."599" -> "对方平台服务器出错（HTTP $code），稍后重试或换其它歌源"
            else -> "请求失败（HTTP $code），稍后再试"
        }
    }
    if (raw.contains("timed out", true) || raw.contains("timeout", true)) {
        return "请求超时了，检查网络或稍后再试"
    }
    if (raw.contains("Unable to resolve host", true)) return "网络没连上，检查一下网络"
    return raw
}
