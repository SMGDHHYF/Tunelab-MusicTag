package com.tunelab.musictag

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import io.github.suqi8.coui.kmp.basic.BasicComponent
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.IconButton
import io.github.suqi8.coui.kmp.basic.Scaffold
import io.github.suqi8.coui.kmp.basic.SmallTopAppBar
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.Back
import io.github.suqi8.coui.kmp.theme.COUITheme

/** 标签历史：最近编辑过标签或歌词的文件，按时间列出，点开继续编辑（Compose + COUI）。 */
class HistoryActivity : ComponentActivity() {

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        setContent {
            val owner = rememberNavigationEventDispatcherOwner(parent = null)
            CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides owner) {
                val controller = rememberAppThemeController()
                COUITheme(controller = controller) {
                    HistoryScreen(
                        onOpenEditor = { uri, name ->
                            startActivity(Intent(this, EditorActivity::class.java).apply {
                                setData(Uri.parse(uri)); putExtra("name", name)
                            })
                        },
                        onOpenLyric = { uri, name ->
                            startActivity(Intent(this, LyricActivity::class.java).apply {
                                setData(Uri.parse(uri)); putExtra("name", name)
                            })
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun HistoryScreen(
    onOpenEditor: (String, String) -> Unit,
    onOpenLyric: (String, String) -> Unit
) {
    val ctx = LocalContext.current
    val list = remember { RecentStore.load(ctx) }

    Scaffold(
        topBar = {
            SmallTopAppBar(
                title = "标签历史",
                navigationIcon = {
                    IconButton(onClick = { (ctx as Activity).finish() }) {
                        Icon(COUIIcons.Back, contentDescription = "返回")
                    }
                }
            )
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            if (list.isEmpty()) {
                Box(Modifier.fillMaxSize(), Alignment.Center) {
                    Text("还没有编辑过文件", color = COUITheme.colorScheme.labelSecondary)
                }
            } else {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp)
                ) {
                    items(list, key = { it.uri }) { it ->
                        Card {
                            BasicComponent(
                                title = it.name.ifEmpty { "未命名" },
                                summary = (if (it.kind == 1) "歌词" else "标签") + " · " + Util.friendlyTime(it.time),
                                onClick = {
                                    if (it.kind == 1) onOpenLyric(it.uri, it.name)
                                    else onOpenEditor(it.uri, it.name)
                                }
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                }
            }
        }
    }
}
