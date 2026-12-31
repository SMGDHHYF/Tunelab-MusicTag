package com.tunelab.musictag

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.navigationevent.compose.rememberNavigationEventDispatcherOwner
import io.github.suqi8.coui.kmp.basic.BasicComponent
import io.github.suqi8.coui.kmp.basic.Button
import io.github.suqi8.coui.kmp.basic.ButtonDefaults
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.IconButton
import io.github.suqi8.coui.kmp.basic.Scaffold
import io.github.suqi8.coui.kmp.basic.SmallTopAppBar
import io.github.suqi8.coui.kmp.basic.Switch
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.Back
import io.github.suqi8.coui.kmp.layout.DialogButtonBar
import io.github.suqi8.coui.kmp.layout.DialogButtonBarAction
import io.github.suqi8.coui.kmp.preference.OverlayDropdownPreference
import io.github.suqi8.coui.kmp.theme.COUITheme
import com.tunelab.musictag.plugin.AppUpdate
import com.tunelab.musictag.plugin.PluginStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.net.Uri

/** 设置页（Compose + COUI）：主题浮层选择、短音频过滤、音乐库文件夹入口、缓存、最近记录、日志与崩溃记录。 */
class SettingsActivity : ComponentActivity() {

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        setContent {
            val owner = rememberNavigationEventDispatcherOwner(parent = null)
            CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides owner) {
                val ctx = LocalContext.current
                var themeIndex by remember { mutableStateOf(Util.themeMode(ctx)) }
                val controller = rememberAppThemeController(themeIndex)
                COUITheme(controller = controller) {
                    SettingsScreen(
                        themeIndex = themeIndex,
                        onThemeChange = {
                            themeIndex = it
                            Util.prefs(ctx).edit().putInt("theme_mode", it).apply()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsScreen(
    themeIndex: Int,
    onThemeChange: (Int) -> Unit
) {
    val ctx = LocalContext.current
    val themeItems = listOf("跟随系统", "浅色", "深色")
    var crashStamp by remember { mutableStateOf(Crash.read(ctx)) }
    var showFeedback by remember { mutableStateOf(false) }

    var skipShort by remember { mutableStateOf(Util.prefs(ctx).getBoolean("skip_short", true)) }
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var updateResult by remember { mutableStateOf<AppUpdate.Result?>(null) }
    var pluginCount by remember { mutableStateOf(PluginStore.list(ctx).size) }
    val folderCount = remember(ctx) {
        val raw = Util.prefs(ctx).getString("lib_dirs", "") ?: ""
        raw.split(",").map { it.trim() }.filter { it.isNotEmpty() }.size
    }

    fun toast(s: String) = Toast.makeText(ctx, s, Toast.LENGTH_SHORT).show()

    Scaffold(
        topBar = {
            SmallTopAppBar(
                title = "设置",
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
            Text("设置", style = COUITheme.textStyles.headlineXS)

            Card {
                Column(Modifier) {
                    OverlayDropdownPreference(
                        title = "主题与颜色",
                        items = themeItems,
                        selectedIndex = themeIndex,
                        onSelectedIndexChange = onThemeChange
                    )
                    Divider()
                    BasicComponent(
                        title = "不扫描 60 秒以下音频",
                        summary = "过滤铃声、提示音等短音频",
                        onClick = {
                            skipShort = !skipShort
                            Util.prefs(ctx).edit().putBoolean("skip_short", skipShort).apply()
                        },
                        endActions = {
                            Switch(checked = skipShort, onCheckedChange = {
                                skipShort = it
                                Util.prefs(ctx).edit().putBoolean("skip_short", it).apply()
                            })
                        }
                    )
                    Divider()
                    BasicComponent(
                        title = "插件",
                        summary = if (pluginCount == 0) "未安装，导入 ZIP 即可扩展在线能力"
                        else "已安装 $pluginCount 个",
                        onClick = {
                            ctx.startActivity(Intent(ctx, PluginsActivity::class.java))
                        }
                    )
                    Divider()
                    BasicComponent(
                        title = "音乐库文件夹",
                        summary = if (folderCount == 0) "未指定，扫描全部音频" else "已选 $folderCount 个文件夹",
                        onClick = { ctx.startActivity(Intent(ctx, FoldersActivity::class.java)) }
                    )
                }
            }

            Card {
                Column(Modifier) {
                    BasicComponent(
                        title = "清空缓存",
                        summary = "重新读取歌曲与媒体库",
                        onClick = {
                            MusicLibrary.invalidate()
                            DeviceAudio.invalidate()
                            toast("已清空缓存，回到歌曲页会重新读取")
                        }
                    )
                    Divider()
                    BasicComponent(
                        title = "清空最近记录",
                        summary = "只清列表，不会删除任何文件",
                        onClick = {
                            RecentStore.save(ctx, emptyList())
                            toast("已清空")
                        }
                    )
                }
            }

            Card {
                Column(Modifier) {
                    BasicComponent(
                        title = "版本",
                        summary = versionName(ctx),
                        onClick = { }
                    )
                    Divider()
                    BasicComponent(
                        title = "检测更新",
                        summary = if (checking) "正在检查…" else "从 GitHub Releases 读取最新版本",
                        onClick = {
                            if (checking) return@BasicComponent
                            checking = true
                            scope.launch {
                                val r = withContext(Dispatchers.IO) { AppUpdate.check(ctx) }
                                checking = false
                                updateResult = r
                            }
                        }
                    )
                    Divider()
                    BasicComponent(
                        title = "更新日志",
                        summary = "共 ${Changelog.ENTRIES.size} 个版本",
                        onClick = {
                            try {
                                ctx.startActivity(Intent(ctx, ChangelogActivity::class.java))
                            } catch (t: Throwable) {
                                toast("打不开更新日志：${t.message ?: "未知错误"}")
                            }
                        }
                    )
                    Divider()
                    BasicComponent(
                        title = "崩溃记录",
                        summary = if (crashStamp.isEmpty()) "没有记录" else "有记录，点开反馈",
                        onClick = { showFeedback = true }
                    )
                }
            }
        }
    }

    updateResult?.let { r ->
        Dialog(onDismissRequest = { updateResult = null }) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(r.summary(), style = COUITheme.textStyles.bodyL)
                    Text(
                        "当前版本 " + versionName(ctx) + (if (r.tag.isNotEmpty()) " · 上游 " + r.tag else ""),
                        style = COUITheme.textStyles.bodyXS,
                        color = COUITheme.colorScheme.labelSecondary
                    )
                    if (r.notes.isNotEmpty()) {
                        Text(
                            r.notes,
                            style = COUITheme.textStyles.bodyXS,
                            color = COUITheme.colorScheme.labelSecondary
                        )
                    }
                    if (r.newer) {
                        Button(
                            onClick = {
                                val url = if (r.apkUrl.isNotEmpty()) r.apkUrl else r.pageUrl
                                try {
                                    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                } catch (t: Throwable) {
                                    toast("打不开：" + (t.message ?: "无可用浏览器"))
                                }
                            },
                            colors = ButtonDefaults.buttonColors(),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(if (r.apkUrl.isNotEmpty()) "下载新版本" else "打开发布页") }
                    }
                    DialogButtonBar(
                        negative = null,
                        positive = DialogButtonBarAction(text = "关闭", recommended = true, onClick = { updateResult = null })
                    )
                }
            }
        }
    }

    if (showFeedback) {
        Dialog(onDismissRequest = { showFeedback = false }) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("反馈", style = COUITheme.textStyles.bodyL)
                    Text(
                        "如果出现崩溃以及 bug 问题，请及时反馈，QQ 群：1138480041",
                        style = COUITheme.textStyles.bodyXS,
                        color = COUITheme.colorScheme.labelSecondary
                    )
                    if (crashStamp.isNotEmpty()) {
                        Text(
                            crashStamp,
                            style = COUITheme.textStyles.bodyXS,
                            color = COUITheme.colorScheme.labelSecondary,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = {
                                    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("crash", crashStamp))
                                    toast("已复制")
                                },
                                colors = ButtonDefaults.buttonColors(),
                                modifier = Modifier.weight(1f)
                            ) { Text("复制记录") }
                            Button(
                                onClick = {
                                    Crash.clear(ctx)
                                    crashStamp = Crash.read(ctx)
                                },
                                colors = ButtonDefaults.buttonColors(),
                                modifier = Modifier.weight(1f)
                            ) { Text("清空") }
                        }
                    }
                    DialogButtonBar(
                        negative = DialogButtonBarAction(text = "关闭", onClick = { showFeedback = false }),
                        positive = DialogButtonBarAction(
                            text = "我知道了", recommended = true,
                            onClick = { showFeedback = false }
                        )
                    )
                }
            }
        }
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

private fun versionName(ctx: Context): String = try {
    ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "1.0.0"
} catch (e: Exception) { "1.0.0" }
