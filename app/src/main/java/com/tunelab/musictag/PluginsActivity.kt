package com.tunelab.musictag

import android.app.Activity
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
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
import io.github.suqi8.coui.kmp.basic.SmallTopAppBar
import io.github.suqi8.coui.kmp.basic.Switch
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.basic.TextField
import io.github.suqi8.coui.kmp.basic.TextFieldMode
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.Back
import io.github.suqi8.coui.kmp.icon.extended.Delete
import io.github.suqi8.coui.kmp.icon.extended.Import
import io.github.suqi8.coui.kmp.layout.DialogButtonBar
import io.github.suqi8.coui.kmp.layout.DialogButtonBarAction
import io.github.suqi8.coui.kmp.theme.COUITheme
import com.tunelab.musictag.plugin.PluginManifest
import com.tunelab.musictag.plugin.PluginStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/**
 * 插件管理页：导入 ZIP、按订阅链接安装、启用/停用、卸载。
 *
 * 插件本身放在 files/plugins/<id>/，卸载就是删目录；启用状态存在 SharedPreferences。
 */
class PluginsActivity : ComponentActivity() {

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        setContent {
            val owner = rememberNavigationEventDispatcherOwner(parent = null)
            CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides owner) {
                val ctx = LocalContext.current
                var themeIndex by remember { mutableStateOf(Util.themeMode(ctx)) }
                val controller = rememberAppThemeController(themeIndex)
                COUITheme(controller = controller) {
                    PluginsScreen()
                }
            }
        }
    }
}

@Composable
private fun PluginsScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var plugins by remember { mutableStateOf(PluginStore.list(ctx)) }
    var busy by remember { mutableStateOf("") }
    var showSubscribe by remember { mutableStateOf(false) }
    var subscribeUrl by remember { mutableStateOf(TextFieldValue("")) }
    var pendingDelete by remember { mutableStateOf<PluginManifest?>(null) }

    fun toast(s: String) = Toast.makeText(ctx, s, Toast.LENGTH_SHORT).show()

    fun reload() {
        plugins = PluginStore.list(ctx)
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u: Uri? ->
        if (u == null) return@rememberLauncherForActivityResult
        busy = "正在导入…"
        scope.launch {
            val msg = withContext(Dispatchers.IO) {
                try {
                    val input = ctx.contentResolver.openInputStream(u)
                        ?: return@withContext "打不开这个文件"
                    val list = input.use { PluginStore.installZip(ctx, it) }
                    if (list.isEmpty()) "没有找到可用的插件（manifest.json 缺失或 id/name 为空）"
                    else "已安装 ${list.size} 个插件：" + list.joinToString("、") { it.name }
                } catch (t: Throwable) {
                    "导入失败：" + (t.message ?: t.javaClass.simpleName)
                }
            }
            busy = ""
            toast(msg)
            reload()
        }
    }

    fun installFromUrl(url: String) {
        if (url.isBlank()) return
        busy = "正在下载…"
        scope.launch {
            val msg = withContext(Dispatchers.IO) {
                try {
                    val bytes = downloadBytes(url)
                    // zip 以 PK 开头；其余当 catalog.json 处理
                    if (bytes.size > 2 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) {
                        val list = PluginStore.installZip(ctx, bytes.inputStream())
                        if (list.isEmpty()) "包里没有可用的插件"
                        else "已安装 ${list.size} 个插件：" + list.joinToString("、") { it.name }
                    } else {
                        installCatalog(ctx, String(bytes, Charsets.UTF_8))
                    }
                } catch (t: Throwable) {
                    "安装失败：" + (t.message ?: t.javaClass.simpleName)
                }
            }
            busy = ""
            toast(msg)
            reload()
        }
    }

    Scaffold(
        topBar = {
            SmallTopAppBar(
                title = "插件",
                navigationIcon = {
                    IconButton(onClick = { (ctx as Activity).finish() }) {
                        Icon(COUIIcons.Back, contentDescription = "返回")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("插件", style = COUITheme.textStyles.headlineXS)
            Text(
                "插件给音笺补上「在线找资料」的能力：标签、歌词、封面。本体不含任何平台接口，装什么由你决定。",
                style = COUITheme.textStyles.bodyXS,
                color = COUITheme.colorScheme.labelSecondary
            )

            Button(
                onClick = { importLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) },
                colors = ButtonDefaults.buttonColors(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("导入 ZIP 插件包")
            }

            Button(
                onClick = { showSubscribe = true },
                colors = ButtonDefaults.buttonColors(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("在线订阅（catalog.json 链接）")
            }

            if (busy.isNotEmpty()) {
                Text(busy, style = COUITheme.textStyles.bodyXS, color = COUITheme.colorScheme.labelSecondary)
            }

            if (plugins.isEmpty()) {
                Card {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("还没有装插件", style = COUITheme.textStyles.bodyL)
                        Text(
                            "在插件库下载 ZIP 后点上面的按钮导入；也可以点右上角图标，粘贴 catalog.json 订阅链接。",
                            style = COUITheme.textStyles.bodyXS,
                            color = COUITheme.colorScheme.labelSecondary
                        )
                        Text(
                            "https://github.com/SMGDHHYF/Tunelab-MusicTag-Plugins",
                            style = COUITheme.textStyles.bodyXS,
                            color = COUITheme.colorScheme.labelSecondary
                        )
                    }
                }
            } else {
                Card {
                    Column(Modifier) {
                        plugins.forEachIndexed { i, m ->
                            if (i > 0) Divider()
                            PluginRow(
                                m = m,
                                enabled = PluginStore.enabled(ctx, m.id),
                                onToggle = { on ->
                                    PluginStore.setEnabled(ctx, m.id, on)
                                    reload()
                                },
                                onDelete = { pendingDelete = m }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showSubscribe) {
        Dialog(onDismissRequest = { showSubscribe = false }) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("在线订阅", style = COUITheme.textStyles.bodyL)
                    Text(
                        "粘贴插件包的 ZIP 直链或 catalog.json 订阅链接。订阅链接会装上里面列出的全部插件。",
                        style = COUITheme.textStyles.bodyXS,
                        color = COUITheme.colorScheme.labelSecondary
                    )
                    TextField(
                        value = subscribeUrl,
                        onValueChange = { subscribeUrl = it },
                        label = "https://…/catalog.json",
                        backgroundMode = TextFieldMode.Rectangle,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    DialogButtonBar(
                        negative = DialogButtonBarAction(text = "取消", onClick = { showSubscribe = false }),
                        positive = DialogButtonBarAction(
                            text = "安装", recommended = true,
                            onClick = {
                                showSubscribe = false
                                val u = subscribeUrl.text.trim()
                                if (u.isEmpty()) return@DialogButtonBarAction
                                installFromUrl(u)
                            }
                        )
                    )
                }
            }
        }
    }

    pendingDelete?.let { m ->
        Dialog(onDismissRequest = { pendingDelete = null }) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("卸载 ${m.name}？", style = COUITheme.textStyles.bodyL)
                    Text(
                        "只删插件目录与它的配置，歌曲文件不受影响。",
                        style = COUITheme.textStyles.bodyXS,
                        color = COUITheme.colorScheme.labelSecondary
                    )
                    DialogButtonBar(
                        negative = DialogButtonBarAction(text = "取消", onClick = { pendingDelete = null }),
                        positive = DialogButtonBarAction(
                            text = "卸载", recommended = true,
                            onClick = {
                                PluginStore.delete(ctx, m.id)
                                pendingDelete = null
                                reload()
                                toast("已卸载")
                            }
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun PluginRow(
    m: PluginManifest,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(COUITheme.colorScheme.labelSecondary.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                m.name.take(1),
                style = COUITheme.textStyles.bodyL,
                color = COUITheme.colorScheme.labelSecondary
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(m.name, style = COUITheme.textStyles.bodyL)
            Text(
                buildString {
                    if (m.versionName.isNotEmpty()) append("v").append(m.versionName)
                    if (m.capabilities.isNotEmpty()) {
                        if (isNotEmpty()) append(" · ")
                        append(
                            m.capabilities.joinToString("/") {
                                when (it) {
                                    "searchSongs" -> "标签"
                                    "getLyrics" -> "歌词"
                                    "searchCovers" -> "封面"
                                    else -> it
                                }
                            }
                        )
                    }
                    if (m.description.isNotEmpty()) {
                        if (isNotEmpty()) append(" · ")
                        append(m.description)
                    }
                }.ifEmpty { "无说明" },
                style = COUITheme.textStyles.bodyXS,
                color = COUITheme.colorScheme.labelSecondary
            )
        }
        IconButton(onClick = onDelete) {
            Icon(COUIIcons.Delete, contentDescription = "卸载")
        }
        Switch(checked = enabled, onCheckedChange = onToggle)
    }
}

@Composable
private fun Divider() {
    Box(
        Modifier
            .fillMaxWidth()
            .height(1.dp)
            .padding(horizontal = 16.dp)
            .background(COUITheme.colorScheme.divider)
    )
}

/**
 * 解析订阅索引 catalog.json：逐个下载其中的 zip 并安装。
 * 单条失败不影响其他条，最后汇总一句结果。
 */
private fun installCatalog(ctx: Context, text: String): String {
    val root = org.json.JSONObject(text)
    val arr = root.optJSONArray("plugins") ?: throw IllegalStateException("这个 JSON 里没有 plugins 字段")
    val ok = mutableListOf<String>()
    val bad = mutableListOf<String>()
    for (i in 0 until arr.length()) {
        val item = arr.optJSONObject(i) ?: continue
        val name = item.optString("name", item.optString("id", "未知"))
        val zip = item.optString("zip", "")
        if (zip.isBlank()) { bad.add(name); continue }
        try {
            val bytes = downloadBytes(zip)
            val installed = PluginStore.installZip(ctx, bytes.inputStream())
            if (installed.isEmpty()) bad.add(name) else ok.addAll(installed.map { it.name })
        } catch (t: Throwable) {
            bad.add(name)
        }
    }
    return buildString {
        if (ok.isNotEmpty()) append("已安装 ${ok.size} 个插件：").append(ok.joinToString("、"))
        if (bad.isNotEmpty()) {
            if (isNotEmpty()) append("；")
            append("失败：").append(bad.joinToString("、"))
        }
        if (isEmpty()) append("订阅里没有可安装的插件")
    }
}

private fun downloadBytes(url: String): ByteArray {
    val c = URL(url).openConnection() as HttpURLConnection
    c.connectTimeout = 10000
    c.readTimeout = 20000
    c.setRequestProperty("User-Agent", "TunelabMusicTag")
    try {
        val code = c.responseCode
        if (code < 200 || code >= 300) throw IllegalStateException("HTTP $code")
        val bytes = c.inputStream.use { it.readBytes() }
        if (bytes.size > 12 * 1024 * 1024) throw IllegalStateException("文件过大")
        return bytes
    } finally {
        c.disconnect()
    }
}

@Suppress("unused")
private fun ctxOf(c: Context): Context = c.applicationContext
