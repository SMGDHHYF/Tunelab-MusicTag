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
import java.io.ByteArrayOutputStream
import java.util.Collections

/** 在线匹配：多歌源搜索歌曲，选中后把标题、歌手、专辑、封面、歌词带回编辑器（Compose + COUI）。 */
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
    var source by remember { mutableStateOf(Sources.WY) }
    var status by remember { mutableStateOf("") }
    var songs by remember { mutableStateOf<List<NetMusic.Song>>(emptyList()) }
    val thumbs = remember { mutableStateMapOf<String, Bitmap>() }
    val wordFlags = remember { mutableStateMapOf<Int, Boolean>() }
    var session by remember { mutableStateOf(0) }
    var applying by remember { mutableStateOf(false) }

    fun toast(s: String) = Toast.makeText(ctx, s, Toast.LENGTH_SHORT).show()

    fun metaOf(s: NetMusic.Song): String {
        val m = s.artist
        val parts = mutableListOf<String>()
        if (m.isNotEmpty()) parts.add(m)
        if (s.album.isNotEmpty()) parts.add(s.album)
        if (s.year.isNotEmpty()) parts.add(s.year)
        return parts.joinToString(" · ")
    }

    fun timeOf(s: NetMusic.Song): String {
        val dur = NetMusic.fmtDuration(s.durationMs)
        return if (s.no > 0) "#${s.no}  $dur" else dur
    }

    fun probeWord(list: List<NetMusic.Song>, my: Int) {
        val n = minOf(8, list.size)
        for (i in 0 until n) {
            val index = i
            scope.launch(Dispatchers.IO) {
                try {
                    val l = Sources.lyric(list[index])
                    if (!l.hasWord()) return@launch
                    withContext(Dispatchers.Main) {
                        if (my == session) wordFlags[index] = true
                    }
                } catch (_: Exception) {
                }
            }
        }
    }

    fun render(list: List<NetMusic.Song>, my: Int) {
        if (my != session) return
        if (!artistHint.isEmpty()) {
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
        wordFlags.clear()
        status = if (list.isEmpty()) "没有找到，换个写法试试，比如「歌名 歌手」"
        else "共 ${list.size} 条结果，点一条应用"
        probeWord(list, my)
    }

    fun doSearch() {
        val kw = query.text.trim()
        if (kw.isEmpty()) {
            toast("先输入歌名或歌手")
            return
        }
        session++
        val my = session
        status = "正在 ${Sources.label(source)} 搜索…"
        songs = emptyList()
        wordFlags.clear()
        scope.launch(Dispatchers.IO) {
            try {
                val list = Sources.search(kw, source)
                withContext(Dispatchers.Main) { render(list, my) }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    if (my == session) {
                        status = "没搜到（${e.javaClass.simpleName}），检查一下网络或换个关键词"
                    }
                }
            }
        }
    }

    fun ensureThumb(url: String) {
        if (thumbs.containsKey(url)) return
        scope.launch(Dispatchers.IO) {
            try {
                val raw = Sources.bytes(url)
                val bmp = decode(raw, 200)
                if (bmp != null) thumbs[url] = bmp
            } catch (_: Exception) {
            }
        }
    }

    fun apply(song: NetMusic.Song) {
        if (applying) return
        applying = true
        status = "正在获取歌词和封面…"
        scope.launch(Dispatchers.IO) {
            var lyric = ""
            var scrolling = false
            var wordLines = 0
            var cover: ByteArray? = null
            try {
                val l = Sources.lyric(song)
                if (l.hasWord()) {
                    lyric = l.wordA2
                    scrolling = true
                    wordLines = LrcUtil.countWordLines(l.wordA2)
                }
                if (lyric.trim().isEmpty()) lyric = l.lrc
            } catch (_: Exception) {
            }
            // 封面单独取，失败不影响标签与歌词带回
            try {
                val pic = Sources.coverFor(song)
                if (pic.isNotEmpty()) cover = compressCover(Sources.bytes(pic))
            } catch (_: Exception) {
            }
            val data = Intent().apply {
                putExtra("field", field)
                putExtra("title", song.name)
                putExtra("artist", song.artist)
                putExtra("album", song.album)
                putExtra("year", song.year)
                putExtra("track", if (song.no > 0) song.no.toString() else "")
                putExtra("lyric", lyric)
                putExtra("scrolling", scrolling)
                putExtra("wordLines", wordLines)
                putExtra("cover", cover)
            }
            withContext(Dispatchers.Main) { applying = false; onResult(data) }
        }
    }

    LaunchedEffect(Unit) {
        if (startQuery.trim().isNotEmpty()) doSearch()
    }

    val sources = listOf(
        Sources.WY to "网易云",
        Sources.QQ to "QQ音乐",
        Sources.KG to "酷狗",
        Sources.KW to "酷我"
    )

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
            // 歌源切换
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                sources.forEach { (key, label) ->
                    val on = key == source
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (on) COUITheme.colorScheme.primary.copy(alpha = 0.12f)
                                else COUITheme.colorScheme.backgroundWithCard
                            )
                            .clickable {
                                if (key == source) return@clickable
                                source = key
                                if (query.text.trim().isNotEmpty()) doSearch()
                            },
                        Alignment.Center
                    ) {
                        Text(
                            label,
                            style = COUITheme.textStyles.bodyXS,
                            color = if (on) COUITheme.colorScheme.primary
                            else COUITheme.colorScheme.labelPrimary,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Text(
                "选一个歌源，输入歌名或歌手。选中结果后会把标题、歌手、专辑、封面和歌词一起填进去；有逐字歌词的会标「逐字」。",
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
                itemsIndexed(songs) { index, song ->
                    OnlineRow(
                        song = song,
                        meta = metaOf(song),
                        time = timeOf(song),
                        word = wordFlags[index] == true,
                        thumb = thumbs[song.picUrl],
                        onThumb = { ensureThumb(song.picUrl) },
                        onClick = { apply(song) }
                    )
                }
            }
        }
    }
}

@Composable
private fun OnlineRow(
    song: NetMusic.Song,
    meta: String,
    time: String,
    word: Boolean,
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
                LaunchedEffect(song.picUrl) { onThumb() }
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
                    song.name,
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

            Spacer(Modifier.size(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    time,
                    style = COUITheme.textStyles.bodyXS,
                    color = COUITheme.colorScheme.labelSecondary
                )
                if (word) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        "逐字",
                        style = COUITheme.textStyles.caption,
                        color = COUITheme.colorScheme.primary
                    )
                }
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
