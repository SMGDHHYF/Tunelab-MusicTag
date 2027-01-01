package com.tunelab.musictag

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.navigationevent.compose.rememberNavigationEventDispatcherOwner
import io.github.suqi8.coui.kmp.basic.Button
import io.github.suqi8.coui.kmp.basic.ButtonDefaults
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.Scaffold
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.basic.TextField
import io.github.suqi8.coui.kmp.basic.TextFieldMode
import io.github.suqi8.coui.kmp.layout.DialogButtonBar
import io.github.suqi8.coui.kmp.layout.DialogButtonBarAction
import io.github.suqi8.coui.kmp.theme.COUITheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 歌词编辑：.lrc 文本编辑、时间轴整体偏移、整理、嵌入歌曲标签、时间轴二级编辑（Compose + COUI）。 */
class LyricActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val data = intent.data
        val n = intent.getStringExtra("name")
        val name = if (n.isNullOrEmpty()) "新建歌词.lrc" else n
        setContent {
            val owner = rememberNavigationEventDispatcherOwner(parent = null)
            CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides owner) {
                val controller = rememberAppThemeController()
                COUITheme(controller = controller) {
                    LyricScreen(uri = data, name = name)
                }
            }
        }
    }
}

private data class CopyCtx(val raw: ByteArray, val text: String, val reason: String)

@Composable
private fun LyricScreen(uri: Uri?, name: String) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var currentUri by remember { mutableStateOf(uri) }
    var currentName by remember { mutableStateOf(name) }
    var lyrics by remember { mutableStateOf(TextFieldValue("")) }
    var showAudioDialog by remember { mutableStateOf(false) }
    var copyCtx by remember { mutableStateOf<CopyCtx?>(null) }

    fun toast(s: String) = Toast.makeText(ctx, s, Toast.LENGTH_SHORT).show()

    fun tipText(): String {
        val text = lyrics.text
        val n = LrcUtil.countTimestamps(text)
        // Kotlin 的 split(limit) 不接受负数，之前写 limit = -1 会直接抛
        // IllegalArgumentException: Limit must be non-negative，输入第一行字就闪退
        val lines = if (text.isEmpty()) 0 else text.count { it == '\n' } + 1
        return "$n 行时间轴 · 共 $lines 行"
    }

    fun load() {
        val u = currentUri ?: return
        scope.launch(Dispatchers.IO) {
            try {
                val input = ctx.contentResolver.openInputStream(u) ?: throw java.io.IOException("no stream")
                val raw = Util.readAll(input)
                input.close()
                val text = Util.decodeText(raw)
                withContext(Dispatchers.Main) { lyrics = TextFieldValue(text) }
            } catch (_: Exception) {
                withContext(Dispatchers.Main) { toast("读取失败") }
            }
        }
    }

    fun shift(deltaMs: Int) {
        val text = lyrics.text
        if (LrcUtil.countTimestamps(text) == 0) {
            toast("还没有时间标签可以调整")
            return
        }
        lyrics = TextFieldValue(LrcUtil.offsetAll(text, deltaMs))
        toast(if (deltaMs > 0) "已整体延后 0.5 秒" else "已整体提前 0.5 秒")
    }

    fun writeText(target: Uri, text: String, switchTarget: Boolean) {
        scope.launch(Dispatchers.IO) {
            var err: String? = null
            try {
                val os = ctx.contentResolver.openOutputStream(target, "wt")
                if (os == null) throw java.io.IOException("no stream")
                os.write(text.toByteArray(Charsets.UTF_8))
                os.flush()
                os.close()
            } catch (e: Throwable) {
                err = e.javaClass.simpleName
            }
            val e2 = err
            withContext(Dispatchers.Main) {
                if (e2 == null) {
                    if (switchTarget) {
                        currentUri = target
                        currentName = Util.queryName(ctx, target)
                        RecentStore.add(ctx, target.toString(), currentName, 1)
                        toast("已保存到 " + currentName)
                    } else {
                        RecentStore.add(ctx, target.toString(), currentName, 1)
                        toast("已保存")
                    }
                } else {
                    toast("保存失败：$e2，试试另存为")
                }
            }
        }
    }

    fun embedInto(target: Uri, text: String) {
        toast("正在写入标签…")
        scope.launch(Dispatchers.IO) {
            var err: String? = null
            var raw: ByteArray? = null
            try {
                val input = ctx.contentResolver.openInputStream(target) ?: throw java.io.IOException("no stream")
                raw = Util.readAll(input)
                input.close()
                val out = TagWriter.withLyrics(raw, text)
                if (out == null) {
                    err = "只认 MP3 / FLAC / M4A"
                } else {
                    var os: java.io.OutputStream? = try {
                        ctx.contentResolver.openOutputStream(target, "rwt")
                    } catch (_: Exception) { null }
                    if (os == null) throw java.io.IOException("没有写入权限")
                    os.write(out)
                    os.flush()
                    os.close()
                }
            } catch (e: Exception) {
                err = e.javaClass.simpleName
            }
            val e2 = err
            val kept = raw
            withContext(Dispatchers.Main) {
                if (e2 == null) {
                    toast("已写进这首歌的歌词标签")
                } else {
                    kept?.let { copyCtx = CopyCtx(it, text, e2) }
                        ?: toast("写不进原文件：$e2")
                }
            }
        }
    }

    fun writeCopy(target: Uri) {
        val c = copyCtx ?: run { toast("源文件已经读不到了"); return }
        val src = c.raw
        val text = c.text
        scope.launch(Dispatchers.IO) {
            var err: String? = null
            try {
                val out = TagWriter.withLyrics(src, text)
                if (out == null) throw java.io.IOException("format")
                val os = ctx.contentResolver.openOutputStream(target, "wt")
                if (os == null) throw java.io.IOException("no stream")
                os.write(out)
                os.flush()
                os.close()
            } catch (e: Exception) {
                err = e.javaClass.simpleName
            }
            val e2 = err
            withContext(Dispatchers.Main) {
                toast(if (e2 == null) "副本已保存" else "保存失败：$e2")
                copyCtx = null
            }
        }
    }

    val timelineLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val lyr = result.data?.getStringExtra(TimelineActivity.EXTRA_RESULT)
            if (lyr != null) {
                lyrics = TextFieldValue(LrcUtil.tidy(lyr))
                toast("时间轴已带回，记得保存")
            }
        }
    }

    val pickAudioLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u == null) return@rememberLauncherForActivityResult
        embedInto(u, lyrics.text.trim())
    }

    val saveAsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { u ->
        if (u == null) return@rememberLauncherForActivityResult
        writeText(u, lyrics.text, switchTarget = true)
    }

    val copyAudioLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/*")) { u ->
        if (u == null) return@rememberLauncherForActivityResult
        writeCopy(u)
    }

    fun saveAs() {
        val fileName = if (currentName.lowercase().endsWith(".lrc")) currentName
        else Util.baseName(currentName) + ".lrc"
        saveAsLauncher.launch(fileName)
    }

    fun save() {
        val u = currentUri
        if (u == null) {
            saveAs()
            return
        }
        if (isAudioName(currentName)) {
            showAudioDialog = true
            return
        }
        writeText(u, lyrics.text, switchTarget = false)
    }

    fun openTimeline() {
        val i = Intent(ctx, TimelineActivity::class.java)
        currentUri?.let { i.data = it }
        i.putExtra("name", currentName)
        i.putExtra(TimelineActivity.EXTRA_LYRICS, lyrics.text)
        try {
            timelineLauncher.launch(i)
        } catch (_: Exception) {
            toast("打不开时间轴编辑器")
        }
    }

    fun copyAudio(text: String) {
        val fileName = Util.baseName(currentName) + "（含歌词）" +
            if (currentName.lowercase().endsWith(".flac")) ".flac" else ".mp3"
        copyAudioLauncher.launch(fileName)
    }

    LaunchedEffect(Unit) { load() }

    Scaffold(
        topBar = {
            CouiTopBar(
                title = currentName,
                onBack = { (ctx as? android.app.Activity)?.finish() },
                actions = {
                    Button(onClick = { save() }, colors = ButtonDefaults.buttonColorsPrimary()) { Text("保存") }
                }
            )
        }
    ) { padding ->
        CouiPanelScroll(padding.calculateTopPadding()) {
            Text(tipText(), style = COUITheme.textStyles.bodyM, color = COUITheme.colorScheme.labelSecondary)
            Spacer(Modifier.height(12.dp))

            if (lyrics.text.isEmpty()) {
                Card {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("新建歌词", style = COUITheme.textStyles.bodyL)
                        Text(
                            "在下方逐行写歌词；点「时间轴」跟随演唱给每句打上时间。\n时间轴格式示例：[00:12.34]歌词内容",
                            style = COUITheme.textStyles.bodyXS,
                            color = COUITheme.colorScheme.labelSecondary
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
            }

            Card {
                Column(Modifier.padding(16.dp)) {
                    TextField(
                        value = lyrics,
                        onValueChange = { lyrics = it },
                        label = "歌词（支持 LRC 时间轴）",
                        backgroundMode = TextFieldMode.Rectangle,
                        minLines = 10,
                        maxLines = 18,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { shift(-500) }, colors = ButtonDefaults.buttonColors(), modifier = Modifier.weight(1f)) { Text("提前0.5s") }
                        Button(onClick = { shift(500) }, colors = ButtonDefaults.buttonColors(), modifier = Modifier.weight(1f)) { Text("延后0.5s") }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            lyrics = TextFieldValue(LrcUtil.tidy(lyrics.text))
                            toast("已整理")
                        }, colors = ButtonDefaults.buttonColors(), modifier = Modifier.weight(1f)) { Text("整理") }
                        Button(onClick = { openTimeline() }, colors = ButtonDefaults.buttonColorsPrimary(), modifier = Modifier.weight(1f)) { Text("时间轴") }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            val text = lyrics.text.trim()
                            if (text.isEmpty()) toast("还没有歌词内容")
                            else if (LrcUtil.countTimestamps(text) == 0) toast("先给歌词打上时间标签再写进歌曲")
                            else pickAudioLauncher.launch(arrayOf("audio/*"))
                        }, colors = ButtonDefaults.buttonColors(), modifier = Modifier.weight(1f)) { Text("嵌入歌曲") }
                        Button(onClick = { saveAs() }, colors = ButtonDefaults.buttonColors(), modifier = Modifier.weight(1f)) { Text("另存为") }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        if (showAudioDialog) {
            Dialog(onDismissRequest = { showAudioDialog = false }) {
                Card {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("这是音频文件", style = COUITheme.textStyles.bodyL)
                        Text(
                            "当前版本可把歌词写进 MP3 / FLAC / M4A，其余音频格式不能用歌词方式直接保存。\n\n可以另存一份 .lrc 歌词文件。",
                            style = COUITheme.textStyles.bodyXS,
                            color = COUITheme.colorScheme.labelSecondary
                        )
                        DialogButtonBar(
                            negative = DialogButtonBarAction(text = "知道了", onClick = { showAudioDialog = false }),
                            positive = DialogButtonBarAction(
                                text = "另存为",
                                recommended = true,
                                onClick = {
                                    showAudioDialog = false
                                    saveAs()
                                }
                            )
                        )
                    }
                }
            }
        }

        copyCtx?.let { c ->
            Dialog(onDismissRequest = { copyCtx = null }) {
                Card {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("写不进原文件", style = COUITheme.textStyles.bodyL)
                        Text(
                            "系统返回：${c.reason}\n\n可以另存一份带歌词的音频副本，原文件不动。",
                            style = COUITheme.textStyles.bodyXS,
                            color = COUITheme.colorScheme.labelSecondary
                        )
                        DialogButtonBar(
                            negative = DialogButtonBarAction(text = "算了", onClick = { copyCtx = null }),
                            positive = DialogButtonBarAction(
                                text = "另存副本",
                                recommended = true,
                                onClick = { copyAudio(c.text) }
                            )
                        )
                    }
                }
            }
        }
    }
}

private fun isAudioName(n: String?): Boolean {
    if (n == null) return false
    val s = n.lowercase()
    val ex = listOf(
        ".mp3", ".flac", ".m4a", ".wav", ".ogg", ".opus", ".ape", ".wma",
        ".aac", ".dsf", ".dff", ".wv", ".mpc", ".tta", ".aif", ".aiff", ".mp4", ".m4b"
    )
    return ex.any { s.endsWith(it) }
}
