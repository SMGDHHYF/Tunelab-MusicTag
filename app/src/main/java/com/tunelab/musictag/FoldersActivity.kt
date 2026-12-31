package com.tunelab.musictag

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.navigationevent.compose.rememberNavigationEventDispatcherOwner
import io.github.suqi8.coui.kmp.basic.Button
import io.github.suqi8.coui.kmp.basic.ButtonDefaults
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.IconButton
import io.github.suqi8.coui.kmp.basic.Scaffold
import io.github.suqi8.coui.kmp.basic.SmallTopAppBar
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.Back
import io.github.suqi8.coui.kmp.icon.extended.Close
import io.github.suqi8.coui.kmp.icon.extended.Folder
import io.github.suqi8.coui.kmp.theme.COUITheme

/** 音乐库文件夹二级页：添加 / 移除参与搜索的本地文件夹。 */
class FoldersActivity : ComponentActivity() {

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        setContent {
            val owner = rememberNavigationEventDispatcherOwner(parent = null)
            CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides owner) {
                val controller = rememberAppThemeController()
                COUITheme(controller = controller) {
                    FoldersScreen()
                }
            }
        }
    }
}

@Composable
private fun FoldersScreen() {
    val ctx = LocalContext.current
    var dirs by remember { mutableStateOf(loadDirs(ctx)) }

    val treeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { u ->
        if (u == null) return@rememberLauncherForActivityResult
        try {
            ctx.contentResolver.takePersistableUriPermission(
                u, Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: Exception) { }
        val next = (dirs + u.toString()).distinct()
        Util.prefs(ctx).edit().putString("lib_dirs", next.joinToString(",")).apply()
        dirs = next
    }

    fun remove(d: String) {
        val next = dirs.filter { it != d }
        Util.prefs(ctx).edit().putString("lib_dirs", next.joinToString(",")).apply()
        dirs = next
    }

    Scaffold(
        topBar = {
            SmallTopAppBar(
                title = "音乐库文件夹",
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
            Text("音乐库文件夹", style = COUITheme.textStyles.headlineXS)
            Text(
                "只搜索添加进来的文件夹；不添加则扫描全部音频。",
                style = COUITheme.textStyles.bodyM,
                color = COUITheme.colorScheme.labelSecondary
            )

            Card {
                Column(Modifier.padding(vertical = 8.dp)) {
                    if (dirs.isEmpty()) {
                        Text(
                            "还没有添加文件夹。",
                            style = COUITheme.textStyles.bodyM,
                            color = COUITheme.colorScheme.labelSecondary,
                            modifier = Modifier.padding(16.dp)
                        )
                    } else {
                        dirs.forEachIndexed { index, d ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    COUIIcons.Folder, contentDescription = null,
                                    tint = COUITheme.colorScheme.labelSecondary
                                )
                                Spacer(Modifier.size(12.dp))
                                Text(
                                    treeName(ctx, Uri.parse(d)),
                                    style = COUITheme.textStyles.bodyM,
                                    maxLines = 1,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(onClick = { remove(d) }) {
                                    Icon(COUIIcons.Close, contentDescription = "移除",
                                        tint = COUITheme.colorScheme.labelSecondary)
                                }
                            }
                            if (index < dirs.lastIndex) Divider()
                        }
                    }
                }
            }

            Button(
                onClick = { treeLauncher.launch(null) },
                colors = ButtonDefaults.buttonColorsPrimary(),
                modifier = Modifier.fillMaxWidth()
            ) { Text("添加文件夹") }
        }
    }
}

private fun loadDirs(ctx: android.content.Context): List<String> {
    val raw = Util.prefs(ctx).getString("lib_dirs", "") ?: ""
    return raw.split(",").map { it.trim() }.filter { it.isNotEmpty() }
}

private fun treeName(ctx: android.content.Context, uri: Uri): String {
    fun fallback(): String {
        val docId = try { DocumentsContract.getTreeDocumentId(uri) } catch (_: Exception) { "" }
        val colon = docId.indexOf(':')
        val rel = if (colon >= 0) docId.substring(colon + 1) else docId
        val name = rel.substringAfterLast('/')
        return name.ifEmpty { uri.lastPathSegment ?: uri.toString() }
    }
    return try {
        val c = ctx.contentResolver.query(
            uri, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null
        )
        c?.use {
            if (it.moveToFirst()) it.getString(0) else fallback()
        } ?: fallback()
    } catch (_: Exception) { fallback() }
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
