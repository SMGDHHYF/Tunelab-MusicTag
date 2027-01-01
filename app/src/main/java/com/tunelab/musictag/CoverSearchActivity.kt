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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.navigationevent.compose.rememberNavigationEventDispatcherOwner
import com.tunelab.musictag.plugin.PluginManifest
import com.tunelab.musictag.plugin.PluginRunner
import com.tunelab.musictag.plugin.PluginStore
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.Scaffold
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.basic.TextField
import io.github.suqi8.coui.kmp.basic.TextFieldMode
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.Music
import io.github.suqi8.coui.kmp.icon.extended.Search
import io.github.suqi8.coui.kmp.theme.COUITheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream

/** 一张候选封面。 */
private data class CoverItem(
    val url: String,
    val source: String,
    val plugin: PluginManifest,
    val album: String = "",
    val date: String = "",
    val title: String = "",
    val artist: String = "",
    val hint: String = ""
)

/**
 * 搜索封面页：歌源 = 已启用的插件（能力带 searchCovers）。
 *
 * 版式参照常见播放器的封面墙：顶部搜索框 + 歌源筛选 chip，两列大图，
 * 每张图左上角标来源、右下角标分辨率，下方是歌名 / 歌手 / 专辑 / 日期。
 */
class CoverSearchActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val startQuery = intent.getStringExtra("query").orEmpty()
        val songTitle = intent.getStringExtra("title").orEmpty()
        val songArtist = intent.getStringExtra("artist").orEmpty()
        val songAlbum = intent.getStringExtra("album").orEmpty()
        setContent {
            val owner = rememberNavigationEventDispatcherOwner(parent = null)
            CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides owner) {
                val controller = rememberAppThemeController()
                COUITheme(controller = controller) {
                    CoverSearchScreen(
                        startQuery = startQuery,
                        songTitle = songTitle,
                        songArtist = songArtist,
                        songAlbum = songAlbum,
                        onBack = { finish() },
                        onPick = { bytes ->
                            setResult(Activity.RESULT_OK, Intent().putExtra("cover", bytes))
                            finish()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun CoverSearchScreen(
    startQuery: String,
    songTitle: String,
    songArtist: String,
    songAlbum: String,
    onBack: () -> Unit,
    onPick: (ByteArray) -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var query by remember { mutableStateOf(startQuery.ifEmpty { listOf(songTitle, songArtist).filter { it.isNotEmpty() }.joinToString(" ") }) }
    var plugins by remember { mutableStateOf<List<PluginManifest>>(emptyList()) }
    var sourceIndex by remember { mutableStateOf(0) }   // 0 = 全部
    var status by remember { mutableStateOf("") }
    var lastErrorHolder by remember { mutableStateOf("") }
    var items by remember { mutableStateOf<List<CoverItem>>(emptyList()) }
    var page by remember { mutableStateOf(1) }
    var loading by remember { mutableStateOf(false) }
    var exhausted by remember { mutableStateOf(false) }
    val pics = remember { mutableStateMapOf<String, Bitmap>() }
    var busy by remember { mutableStateOf("") }

    fun toast(s: String) = Toast.makeText(ctx, s, Toast.LENGTH_SHORT).show()

    fun reloadPlugins() {
        plugins = runCatching {
            PluginStore.list(ctx)
                .filter { PluginStore.enabled(ctx, it.id) && it.has("searchCovers") }
                .sortedBy { it.name }
        }.getOrDefault(emptyList())
        if (sourceIndex > plugins.size) sourceIndex = 0
    }

    fun targets(): List<PluginManifest> =
        if (sourceIndex == 0) plugins else plugins.getOrNull(sourceIndex - 1)?.let { listOf(it) } ?: emptyList()

    fun baseRequest(m: PluginManifest): JSONObject {
        val o = JSONObject()
        val kw = query.trim()
        o.put("keyword", kw)
        o.put("title", if (songTitle.isNotEmpty()) songTitle else kw)
        o.put("artist", songArtist)
        o.put("album", songAlbum)
        o.put("page", page)
        o.put("pageSize", 20)
        o.put("separator", "/")
        o.put("config", JSONObject(PluginStore.config(ctx, m.id)))
        return o
    }

    fun doSearch(reset: Boolean) {
        if (plugins.isEmpty()) {
            toast("还没有能搜封面的插件")
            return
        }
        val kw = query.trim()
        if (kw.isEmpty()) {
            toast("先输入歌名或歌手")
            return
        }
        if (reset) {
            page = 1
            exhausted = false
            items = emptyList()
        }
        val myPage = page
        loading = true
        status = "正在搜索…"
        val list = targets()
        scope.launch {
            val got = withContext(Dispatchers.IO) {
                val out = mutableListOf<CoverItem>()
                var lastError = ""
                for (m in list) {
                    runCatching {
                        val raw = PluginRunner.call(ctx, m, "searchCovers", baseRequest(m))
                        PluginRunner.parseCovers(raw).forEach { url ->
                            if (url.isNotEmpty()) out.add(CoverItem(url = url, source = m.name, plugin = m))
                        }
                    }.onFailure { lastError = friendlyError(it) }
                }
                lastErrorHolder = lastError
                out
            }
            val fresh = got.filter { g -> items.none { it.url == g.url } }
            items = items + fresh
            if (fresh.isEmpty()) {
                exhausted = true
                status = if (items.isEmpty()) {
                    if (lastErrorHolder.isNotEmpty()) "没搜到：" + lastErrorHolder else "没有找到封面，换个写法试试"
                } else "没有更多了"
                if (myPage > 1) toast("没有更多了")
            } else {
                status = "共 ${items.size} 张，点一张替换封面"
            }
            loading = false
        }
    }

    fun loadPic(item: CoverItem) {
        if (pics.containsKey(item.url)) return
        scope.launch(Dispatchers.IO) {
            runCatching {
                val bmp = decodePic(PluginRunner.download(ctx, item.url, item.plugin.id), 400)
                if (bmp != null) withContext(Dispatchers.Main) { pics[item.url] = bmp }
            }
        }
    }

    fun pick(item: CoverItem) {
        if (busy.isNotEmpty()) return
        busy = "正在取封面…"
        scope.launch {
            val bytes = withContext(Dispatchers.IO) {
                runCatching { compressCover(PluginRunner.download(ctx, item.url, item.plugin.id)) }.getOrNull()
            }
            busy = ""
            if (bytes == null) {
                toast("这张图取不下来，换一张试试")
                return@launch
            }
            onPick(bytes)
        }
    }

    LaunchedEffect(Unit) {
        reloadPlugins()
        if (plugins.isNotEmpty()) doSearch(true)
    }

    Scaffold(
        topBar = { CouiTopBar(title = "搜索封面", onBack = onBack) }
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp)
        ) {
            Spacer(Modifier.height(8.dp))

            // 搜索框 + 圆形搜索按钮
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = COUIIcons.Search,
                    contentDescription = null,
                    tint = COUITheme.colorScheme.labelSecondary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.size(8.dp))
                TextField(
                    value = androidx.compose.ui.text.input.TextFieldValue(query),
                    onValueChange = { query = it.text },
                    label = "歌名 / 歌手",
                    backgroundMode = TextFieldMode.Rectangle,
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.size(10.dp))
                Box(
                    Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(COUITheme.colorScheme.primary.copy(alpha = 0.12f))
                        .clickable { doSearch(true) },
                    Alignment.Center
                ) {
                    Icon(
                        imageVector = COUIIcons.Search,
                        contentDescription = "搜索",
                        tint = COUITheme.colorScheme.primary
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            // 歌源筛选：全部 + 每个插件
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                SourceChip(
                    text = "全部",
                    active = sourceIndex == 0,
                    onClick = {
                        if (sourceIndex != 0) {
                            sourceIndex = 0
                            doSearch(true)
                        }
                    }
                )
                plugins.forEachIndexed { i, p ->
                    SourceChip(
                        text = p.name,
                        active = sourceIndex == i + 1,
                        onClick = {
                            if (sourceIndex != i + 1) {
                                sourceIndex = i + 1
                                doSearch(true)
                            }
                        }
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Text(
                if (busy.isNotEmpty()) busy else status,
                style = COUITheme.textStyles.bodyXS,
                color = COUITheme.colorScheme.labelSecondary
            )

            Spacer(Modifier.height(10.dp))

            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                items(items) { item ->
                    CoverCard(
                        item = item,
                        thumb = pics[item.url],
                        title = item.title.ifEmpty { songTitle },
                        artist = item.artist.ifEmpty { songArtist },
                        album = item.album.ifEmpty { songAlbum },
                        onShow = { loadPic(item) },
                        onClick = { pick(item) }
                    )
                }
                if (items.isNotEmpty() && !exhausted) {
                    item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(2) }) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (!loading) {
                                        page += 1
                                        doSearch(false)
                                    }
                                }
                                .padding(vertical = 16.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                if (loading) "加载中…" else "＋ 加载更多",
                                style = COUITheme.textStyles.bodyM,
                                color = COUITheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SourceChip(text: String, active: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(
                if (active) COUITheme.colorScheme.primary
                else COUITheme.colorScheme.backgroundWithCard
            )
            .clickable(onClick = onClick),
        Alignment.Center
    ) {
        Text(
            text,
            style = COUITheme.textStyles.bodyXS,
            color = if (active) COUITheme.colorScheme.backgroundWithCard else COUITheme.colorScheme.labelPrimary,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
        )
    }
}

@Composable
private fun CoverCard(
    item: CoverItem,
    thumb: Bitmap?,
    title: String,
    artist: String,
    album: String,
    onShow: () -> Unit,
    onClick: () -> Unit
) {
    Column(
        Modifier.clickable(onClick = onClick)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(14.dp))
                .background(COUITheme.colorScheme.backgroundWithCard),
            Alignment.Center
        ) {
            LaunchedEffect(item.url) { onShow() }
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
                    tint = COUITheme.colorScheme.labelSecondary
                )
            }

            // 左上：来源
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(COUITheme.colorScheme.primary.copy(alpha = 0.85f))
            ) {
                Text(
                    item.source,
                    style = COUITheme.textStyles.bodyXS,
                    color = COUITheme.colorScheme.backgroundWithCard,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }

            // 右下：分辨率
            if (thumb != null) {
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(COUITheme.colorScheme.labelPrimary.copy(alpha = 0.7f))
                ) {
                    Text(
                        "${thumb.width}×${thumb.height}",
                        style = COUITheme.textStyles.bodyXS,
                        color = COUITheme.colorScheme.backgroundWithCard,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(6.dp))
        Text(
            title.ifEmpty { "未知标题" },
            style = COUITheme.textStyles.bodyM,
            color = COUITheme.colorScheme.labelPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (artist.isNotEmpty()) {
            Text(
                artist,
                style = COUITheme.textStyles.bodyXS,
                color = COUITheme.colorScheme.labelSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (album.isNotEmpty()) {
            Text(
                album,
                style = COUITheme.textStyles.bodyXS,
                color = COUITheme.colorScheme.labelSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun decodePic(raw: ByteArray?, max: Int): Bitmap? {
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
    val bmp = decodePic(raw, 1200) ?: return null
    var quality = 90
    var out: ByteArray? = null
    repeat(3) {
        val bo = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, quality, bo)
        out = bo.toByteArray()
        if (out!!.size <= 400 * 1024) return out
        quality -= 15
    }
    return out
}

/** 与在线匹配页保持一致：把宿主抛出的原始异常翻译成人话 */
private fun friendlyError(t: Throwable): String {
    var raw = t.message ?: t.javaClass.simpleName
    raw = raw.replace("java.lang.RuntimeException: ", "").replace("java.lang.Exception: ", "")
    val code = Regex("HTTP (\\d{3})").find(raw)?.groupValues?.getOrNull(1)
    if (code != null) {
        return when (code) {
            "403", "412" -> "对方平台拒绝访问（HTTP $code）"
            "404" -> "对方平台没有这个接口了（HTTP 404）"
            "429" -> "请求太频繁被限流了（HTTP 429）"
            in "500".."599" -> "对方平台服务器出错（HTTP $code）"
            else -> "请求失败（HTTP $code）"
        }
    }
    if (raw.contains("timed out", true) || raw.contains("timeout", true)) return "请求超时了"
    return raw
}
