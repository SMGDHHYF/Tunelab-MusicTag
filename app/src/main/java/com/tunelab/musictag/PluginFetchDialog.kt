package com.tunelab.musictag

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import io.github.suqi8.coui.kmp.basic.Button
import io.github.suqi8.coui.kmp.basic.ButtonDefaults
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.basic.TextField
import io.github.suqi8.coui.kmp.basic.TextFieldMode
import io.github.suqi8.coui.kmp.layout.DialogButtonBar
import io.github.suqi8.coui.kmp.layout.DialogButtonBarAction
import io.github.suqi8.coui.kmp.theme.COUITheme
import com.tunelab.musictag.plugin.PluginRunner
import com.tunelab.musictag.plugin.PluginStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * 「从插件获取」对话框：选插件 → 搜候选 → 一键套用标签 / 歌词 / 封面。
 *
 * 搜索与下载都在后台线程，插件自身由 PluginRunner 管超时（30 秒）。
 */
@Composable
fun PluginFetchDialog(
    initTitle: String,
    initArtist: String,
    initAlbum: String,
    onDismiss: () -> Unit,
    onApplyTags: (PluginRunner.Song) -> Unit,
    onApplyLyrics: (String) -> Unit,
    onApplyCover: (ByteArray?) -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    // 每次打开弹窗都重新读一遍开关，插件页里刚关掉的不会留在这里
    var plugins by remember { mutableStateOf(PluginStore.list(ctx).filter { PluginStore.enabled(ctx, it.id) }) }
    LaunchedEffect(Unit) {
        plugins = PluginStore.list(ctx).filter { PluginStore.enabled(ctx, it.id) }
    }
    var pluginIndex by remember { mutableStateOf(0) }
    var keyword by remember {
        mutableStateOf(TextFieldValue(listOf(initTitle, initArtist).filter { it.isNotBlank() }.joinToString(" ")))
    }
    var results by remember { mutableStateOf<List<PluginRunner.Song>>(emptyList()) }
    var busy by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }

    fun toast(s: String) = Toast.makeText(ctx, s, Toast.LENGTH_SHORT).show()

    /** 插件在插件页被关掉后，这里也必须立刻拒绝调用。 */
    fun usable(m: com.tunelab.musictag.plugin.PluginManifest): Boolean {
        if (PluginStore.enabled(ctx, m.id)) return true
        message = "「${m.name}」已经在插件页关掉了，重新打开后再试"
        return false
    }

    fun baseRequest(): JSONObject {
        val o = JSONObject()
        o.put("keyword", keyword.text.trim())
        o.put("title", initTitle)
        o.put("artist", initArtist)
        o.put("album", initAlbum)
        o.put("page", 1)
        o.put("pageSize", 20)
        o.put("separator", "/")
        return o
    }

    fun doSearch() {
        if (plugins.isEmpty()) return
        val m = plugins[pluginIndex.coerceIn(0, plugins.lastIndex)]
        if (!usable(m)) return
        busy = "正在通过 ${m.name} 搜索…"
        message = ""
        scope.launch {
            val out = withContext(Dispatchers.IO) {
                try {
                    val req = baseRequest()
                    req.put("config", JSONObject(PluginStore.config(ctx, m.id)))
                    val json = PluginRunner.call(ctx, m, "searchSongs", req)
                    PluginRunner.parseSongs(json)
                } catch (t: Throwable) {
                    message = "搜索失败：" + (t.message ?: t.javaClass.simpleName)
                    emptyList()
                }
            }
            busy = ""
            results = out
            if (out.isEmpty() && message.isEmpty()) message = "没有找到结果，换个关键词试试"
        }
    }

    fun fetchLyrics(song: PluginRunner.Song, m: com.tunelab.musictag.plugin.PluginManifest) {
        if (!usable(m)) return
        busy = "正在取歌词…"
        scope.launch {
            val lrc = withContext(Dispatchers.IO) {
                try {
                    val req = baseRequest()
                    req.put("id", song.id)
                    req.put("title", song.title)
                    req.put("artist", song.artist)
                    req.put("album", song.album)
                    req.put("config", JSONObject(PluginStore.config(ctx, m.id)))
                    PluginRunner.parseLyrics(PluginRunner.call(ctx, m, "getLyrics", req)).lrc
                } catch (t: Throwable) {
                    message = "取歌词失败：" + (t.message ?: t.javaClass.simpleName)
                    ""
                }
            }
            busy = ""
            if (lrc.isNotBlank()) {
                onApplyLyrics(lrc)
                toast("已套用歌词")
            } else if (message.isEmpty()) {
                message = "这个插件没给歌词"
            }
        }
    }

    fun fetchCover(song: PluginRunner.Song, m: com.tunelab.musictag.plugin.PluginManifest) {
        if (!usable(m)) return
        busy = "正在取封面…"
        scope.launch {
            val bytes = withContext(Dispatchers.IO) {
                try {
                    var url = song.coverUrl
                    if (url.isBlank()) {
                        val req = baseRequest()
                        req.put("id", song.id)
                        req.put("title", song.title)
                        req.put("artist", song.artist)
                        req.put("config", JSONObject(PluginStore.config(ctx, m.id)))
                        url = PluginRunner.parseCovers(PluginRunner.call(ctx, m, "searchCovers", req)).firstOrNull() ?: ""
                    }
                    if (url.isBlank()) null else PluginRunner.download(ctx, url, m.id)
                } catch (t: Throwable) {
                    message = "取封面失败：" + (t.message ?: t.javaClass.simpleName)
                    null
                }
            }
            busy = ""
            if (bytes != null && bytes.isNotEmpty()) {
                onApplyCover(bytes)
                toast("已套用封面，保存后写入文件")
            } else if (message.isEmpty()) {
                message = "这个插件没给封面"
            }
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Card(Modifier.fillMaxWidth()) {
            Column(
                Modifier
                    .heightIn(max = 560.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("从插件获取", style = COUITheme.textStyles.bodyL)
                Text(
                    "先装插件（设置 → 插件），这里就能用它补标签、歌词、封面。",
                    style = COUITheme.textStyles.bodyXS,
                    color = COUITheme.colorScheme.labelSecondary
                )

                if (plugins.isEmpty()) {
                    Text(
                        "还没装可用的插件。去 设置 → 插件 导入 ZIP。",
                        style = COUITheme.textStyles.bodyXS,
                        color = COUITheme.colorScheme.labelSecondary
                    )
                } else {
                    Text(
                        "插件（当前 " + plugins[pluginIndex.coerceIn(0, plugins.lastIndex)].name + "）",
                        style = COUITheme.textStyles.bodyXS,
                        color = COUITheme.colorScheme.labelSecondary
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        itemsIndexed(plugins) { i, p ->
                            Button(
                                onClick = { pluginIndex = i },
                                colors = ButtonDefaults.buttonColors()
                            ) { Text(if (i == pluginIndex) "✓ " + p.name else p.name) }
                        }
                    }

                    TextField(
                        value = keyword,
                        onValueChange = { keyword = it },
                        label = "歌名 歌手",
                        backgroundMode = TextFieldMode.Rectangle,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Button(
                        onClick = { doSearch() },
                        colors = ButtonDefaults.buttonColors(),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("搜索") }

                    if (busy.isNotEmpty()) {
                        Text(busy, style = COUITheme.textStyles.bodyXS, color = COUITheme.colorScheme.labelSecondary)
                    }
                    if (message.isNotEmpty()) {
                        Text(message, style = COUITheme.textStyles.bodyXS, color = COUITheme.colorScheme.labelSecondary)
                    }

                    if (results.isNotEmpty()) {
                        val m = plugins[pluginIndex.coerceIn(0, plugins.lastIndex)]
                        Column(
                            Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            results.forEach { song ->
                                Column(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(COUITheme.colorScheme.divider.copy(alpha = 0.25f))
                                        .padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(song.line(), style = COUITheme.textStyles.bodyXS)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = {
                                                onApplyTags(song)
                                                toast("已套用标签，记得保存")
                                            },
                                            colors = ButtonDefaults.buttonColors()
                                        ) { Text("标签") }
                                        if (m.has("getLyrics")) {
                                            Button(
                                                onClick = { fetchLyrics(song, m) },
                                                colors = ButtonDefaults.buttonColors()
                                            ) { Text("歌词") }
                                        }
                                        if (m.has("searchCovers")) {
                                            Button(
                                                onClick = { fetchCover(song, m) },
                                                colors = ButtonDefaults.buttonColors()
                                            ) { Text("封面") }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                DialogButtonBar(
                    negative = null,
                    positive = DialogButtonBarAction(text = "关闭", recommended = true, onClick = onDismiss)
                )
            }
        }
    }
}
