package com.tunelab.musictag

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.navigationevent.compose.rememberNavigationEventDispatcherOwner
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.IconButton
import io.github.suqi8.coui.kmp.basic.Scaffold
import io.github.suqi8.coui.kmp.basic.SmallTopAppBar
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.Back
import io.github.suqi8.coui.kmp.theme.COUITheme

/** 一条更新日志：版本号、日期、说明行。 */
private data class ChangelogEntry(
    val version: String,
    val date: String,
    val lines: List<String>
)

/** 更新日志：按版本分组，最新在上（Compose + COUI）。 */
class ChangelogActivity : ComponentActivity() {

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        try {
            setContent {
                val owner = rememberNavigationEventDispatcherOwner(parent = null)
                CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides owner) {
                    val controller = rememberAppThemeController()
                    COUITheme(controller = controller) {
                        ChangelogScreen()
                    }
                }
            }
        } catch (t: Throwable) {
            setContentView(android.widget.ScrollView(this).apply {
                addView(android.widget.TextView(this@ChangelogActivity).apply {
                    text = "更新日志打开失败：\n\n" + t.stackTraceToString()
                    textSize = 13f
                    setPadding(32, 48, 32, 48)
                })
            })
        }
    }
}

@Composable
private fun ChangelogScreen() {
    val ctx = LocalContext.current
    val entries = remember { loadEntries() }

    Scaffold(
        topBar = {
            SmallTopAppBar(
                title = "更新日志",
                navigationIcon = {
                    IconButton(onClick = { (ctx as Activity).finish() }) {
                        Icon(COUIIcons.Back, contentDescription = "返回")
                    }
                }
            )
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            if (entries.isEmpty()) {
                Box(Modifier.fillMaxSize(), Alignment.Center) {
                    Text("暂无更新日志", color = COUITheme.colorScheme.labelSecondary)
                }
            } else {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(entries) { entry ->
                        val first = entry === entries.first()
                        Card {
                            Column(
                                Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = entry.version + if (first) "（当前）" else "",
                                        style = COUITheme.textStyles.headlineXS,
                                        color = if (first) COUITheme.colorScheme.primary
                                        else COUITheme.colorScheme.labelPrimary
                                    )
                                    if (entry.date.isNotEmpty()) {
                                        Text(
                                            entry.date,
                                            style = COUITheme.textStyles.bodyXS,
                                            color = COUITheme.colorScheme.labelSecondaryVariant
                                        )
                                    }
                                }
                                entry.lines.forEach { line ->
                                    Text(
                                        text = "· $line",
                                        style = COUITheme.textStyles.bodyM,
                                        color = COUITheme.colorScheme.labelSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 从 Java 二维数组转成列表，逐项做空值与越界兜底，避免二级页索引越界崩溃。 */
private fun loadEntries(): List<ChangelogEntry> {
    val out = ArrayList<ChangelogEntry>()
    try {
        val raw = Changelog.ENTRIES
        for (e in raw) {
            if (e == null || e.size < 2) continue
            val version = e[0] ?: ""
            val date = e[1] ?: ""
            val lines = ArrayList<String>()
            for (k in 2 until e.size) {
                val v = e[k]
                if (v != null && v.isNotEmpty()) lines.add(v)
            }
            out.add(ChangelogEntry(version, date, lines))
        }
    } catch (_: Throwable) {
    }
    return out
}
