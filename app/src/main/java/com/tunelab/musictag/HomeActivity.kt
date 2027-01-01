package com.tunelab.musictag

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.navigationevent.compose.rememberNavigationEventDispatcherOwner
import io.github.suqi8.coui.kmp.basic.BasicComponent
import io.github.suqi8.coui.kmp.basic.Button
import io.github.suqi8.coui.kmp.basic.ButtonDefaults
import io.github.suqi8.coui.kmp.basic.COUIScrollBehavior
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.FloatingNavigationBar
import io.github.suqi8.coui.kmp.basic.FloatingNavigationBarDefaults
import io.github.suqi8.coui.kmp.basic.FloatingNavigationBarItem
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.IconButton
import io.github.suqi8.coui.kmp.basic.LinearProgressIndicator
import io.github.suqi8.coui.kmp.basic.Scaffold
import io.github.suqi8.coui.kmp.basic.PullToRefresh
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.basic.TextField
import io.github.suqi8.coui.kmp.basic.TextFieldMode
import io.github.suqi8.coui.kmp.basic.TopAppBar
import io.github.suqi8.coui.kmp.basic.TopAppBarSearchBar
import io.github.suqi8.coui.kmp.basic.TopAppBarSearchState
import io.github.suqi8.coui.kmp.basic.rememberTopAppBarState
import io.github.suqi8.coui.kmp.basic.rememberTopAppBarSearchState
import io.github.suqi8.coui.kmp.basic.topAppBarSearchContent
import io.github.suqi8.coui.kmp.basic.topAppBarSearchResults
import io.github.suqi8.coui.kmp.layout.DialogButtonBar
import io.github.suqi8.coui.kmp.layout.DialogButtonBarAction
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.Back
import io.github.suqi8.coui.kmp.icon.extended.Close
import io.github.suqi8.coui.kmp.icon.extended.Replace
import io.github.suqi8.coui.kmp.icon.extended.SelectAll
import io.github.suqi8.coui.kmp.icon.extended.Folder
import io.github.suqi8.coui.kmp.icon.extended.Music
import io.github.suqi8.coui.kmp.icon.extended.Notes
import io.github.suqi8.coui.kmp.icon.extended.NotesFill
import io.github.suqi8.coui.kmp.icon.extended.Settings
import io.github.suqi8.coui.kmp.theme.COUITheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/** 歌词选中态：库内无实心钢笔图标，内联一枚 24dp 实心编辑笔。 */
private val LyricFill: ImageVector by lazy {
    ImageVector.Builder(
        name = "LyricFill",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        addPath(
            pathData = addPathNodes(
                "M3 17.25V21h3.75L17.81 9.94l-3.75-3.75L3 17.25zM20.71 7.04c.39-.39.39-1.02 0-1.41l-2.34-2.34c-.39-.39-1.02-.39-1.41 0l-1.83 1.83 3.75 3.75 1.83-1.83z"
            ),
            fill = SolidColor(Color.Black)
        )
    }.build()
}

/** 批量选择：24dp 对勾。 */
private val CheckFill: ImageVector by lazy {
    ImageVector.Builder(
        name = "CheckFill",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        addPath(
            pathData = addPathNodes(
                "M9 16.17 4.83 12l-1.42 1.41L9 19 21 7l-1.41-1.41z"
            ),
            fill = SolidColor(Color.Black)
        )
    }.build()
}

/**
 * 主页：Compose + COUI（ColorOS 17）。
 * 歌曲页走系统媒体库；标签 / 歌词 / 转换为原生 COUI 面板，点行进编辑器、歌词页或历史。
 */
class HomeActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val savedCrash = Crash.read(this)
        Crash.clear(this)
        if (savedCrash.isNotBlank()) {
            showCrash(savedCrash)
            return
        }

        try {
            setContent {
                // COUI 的 SearchBar 内部会调 NavigationBackHandler，需要根 DispatcherOwner
                val dispatcherOwner = rememberNavigationEventDispatcherOwner(parent = null)
                CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides dispatcherOwner) {
                    val controller = rememberAppThemeController()
                    COUITheme(controller = controller) {
                        HomeScreen(
                            onOpenEditor = { uri, name ->
                                startActivity(Intent(this, EditorActivity::class.java).apply {
                                    setData(Uri.parse(uri))
                                    putExtra("name", name)
                                })
                            },
                            onOpenLyric = { uri, name ->
                                startActivity(Intent(this, LyricActivity::class.java).apply {
                                    setData(Uri.parse(uri))
                                    putExtra("name", name)
                                })
                            },
                            onNewLyric = {
                                startActivity(Intent(this, LyricActivity::class.java))
                            },
                            onOpenHistory = {
                                startActivity(Intent(this, HistoryActivity::class.java))
                            },
                            onOpenSettings = {
                                startActivity(Intent(this, SettingsActivity::class.java))
                            }
                        )
                    }
                }
            }
        } catch (t: Throwable) {
            showCrash(t.stackTraceToString())
        }
    }

    private fun showCrash(stack: String) {
        val text = TextView(this).apply {
            text = "启动时出现异常：\n\n$stack"
            textSize = 13f
            setTextColor(0xFF222222.toInt())
            setPadding(32, 48, 32, 48)
            setOnClickListener {
                val cm = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newPlainText("crash", stack))
                android.widget.Toast.makeText(this@HomeActivity, "堆栈已复制", android.widget.Toast.LENGTH_SHORT).show()
            }
        }
        setContentView(ScrollView(this).apply { addView(text) })
    }
}

@Composable
private fun HomeScreen(
    onOpenEditor: (String, String) -> Unit,
    onOpenLyric: (String, String) -> Unit,
    onNewLyric: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenSettings: () -> Unit
) {
    var selectedTab by remember { mutableStateOf(0) }
    var batchMode by rememberSaveable { mutableStateOf(false) }
    // 选中集合用 Map 存：查询 O(1)；列表项各自用 derivedStateOf 订阅自己那一条，
    // 勾选一行时只有真正切换的可见项重组，不会让整屏歌单重画一遍。
    val selected = remember { mutableStateMapOf<String, Boolean>() }
    var showBatchDialog by remember { mutableStateOf(false) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val searchState = rememberTopAppBarSearchState(active = searching)

    fun switchTab(i: Int) {
        selectedTab = i
        if (i != 0) { searching = false; query = "" }
    }

    val tipCtx = LocalContext.current
    val tipPrefs = remember { Util.prefs(tipCtx) }
    var showTip by remember { mutableStateOf(!tipPrefs.getBoolean("tip_suppress", false)) }

    val topAppBarState = rememberTopAppBarState()
    val scrollBehavior = COUIScrollBehavior(state = topAppBarState)

    Scaffold(
        topBar = {
            TopAppBar(
                title = "音笺",
                searchState = searchState,
                scrollBehavior = scrollBehavior,
                actions = {
                    if (selectedTab == 0) {
                        IconButton(onClick = {
                            batchMode = !batchMode
                            selected.clear()
                        }) {
                            Icon(
                                imageVector = if (batchMode) COUIIcons.Close else COUIIcons.SelectAll,
                                contentDescription = "批量选择"
                            )
                        }
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(imageVector = COUIIcons.Settings, contentDescription = "设置")
                    }
                },
                bottomContent = {
                    if (selectedTab == 0) {
                        TopAppBarSearchBar(
                            query = query,
                            onQueryChange = { query = it },
                            expanded = searching,
                            onExpandedChange = {
                                searching = it
                                if (!it) query = ""
                            },
                            cancelText = "取消",
                            label = "搜索歌曲"
                        )
                    }
                }
            )
        },
        bottomBar = {
            val navColors = FloatingNavigationBarDefaults.itemColors(
                selectedColor = COUITheme.colorScheme.labelPrimary,
                unselectedColor = COUITheme.colorScheme.labelSecondary,
                disabledColor = COUITheme.colorScheme.labelSecondaryVariant
            )
            FloatingNavigationBar(
                materialEffect = true
            ) {
                FloatingNavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { switchTab(0) },
                    icon = COUIIcons.Music,
                    selectedIcon = COUIIcons.Music,
                    label = "歌曲",
                    colors = navColors
                )
                FloatingNavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { switchTab(1) },
                    icon = COUIIcons.Notes,
                    selectedIcon = COUIIcons.NotesFill,
                    label = "艺术家",
                    colors = navColors
                )
                FloatingNavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { switchTab(2) },
                    icon = LyricFill,
                    selectedIcon = LyricFill,
                    label = "歌词",
                    colors = navColors
                )
                FloatingNavigationBarItem(
                    selected = selectedTab == 3,
                    onClick = { switchTab(3) },
                    icon = COUIIcons.Replace,
                    selectedIcon = COUIIcons.Replace,
                    label = "文件转换",
                    colors = navColors
                )
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(PaddingValues(top = padding.calculateTopPadding())).nestedScroll(scrollBehavior.nestedScrollConnection)) {
            when (selectedTab) {
                0 -> BrowserPanel(
                    searchState = searchState,
                    query = query,
                    onOpenEditor = onOpenEditor,
                    onOpenLyric = onOpenLyric,
                    batchMode = batchMode,
                    selected = selected,
                    onToggle = { u ->
                        if (selected.containsKey(u)) selected.remove(u) else selected[u] = true
                    }
                )
                1 -> ArtistsPanel(
                    onOpenEditor = onOpenEditor,
                    onOpenHistory = onOpenHistory
                )
                2 -> LyricsPanel(
                    onOpenLyric = onOpenLyric,
                    onNewLyric = onNewLyric,
                    onOpenHistory = onOpenHistory
                )
                3 -> ConvertPanel(onOpenEditor = onOpenEditor)
            }

            if (batchMode) {
                Box(Modifier.fillMaxSize(), Alignment.BottomCenter) {
                    Card(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 96.dp)) {
                        Row(
                            Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                "已选 ${selected.size} 首",
                                style = COUITheme.textStyles.bodyM,
                                color = COUITheme.colorScheme.labelPrimary
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(enabled = selected.isNotEmpty(), onClick = { showBatchDialog = true }) {
                                    Text("批量编辑标签")
                                }
                            }
                        }
                    }
                }
            }

            if (showBatchDialog) {
                BatchEditDialog(
                    uris = selected.keys.toList(),
                    onDone = {
                        showBatchDialog = false
                        batchMode = false
                        selected.clear()
                    },
                    onDismiss = { showBatchDialog = false }
                )
            }

            if (showTip) {
                Dialog(onDismissRequest = { showTip = false }) {
                    Card {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("温馨提示", style = COUITheme.textStyles.bodyL)
                            Text(
                                "目前本软件的 COUI-Kit 风格仍处于逐步调试和内测之中，目前仍有较多 bug，如出现 bug 请及时反馈，音笺软件 QQ 交流群：1138480041",
                                style = COUITheme.textStyles.bodyXS,
                                color = COUITheme.colorScheme.labelSecondary
                            )
                            DialogButtonBar(
                                negative = DialogButtonBarAction(text = "不再提醒", onClick = {
                                    tipPrefs.edit().putBoolean("tip_suppress", true).apply()
                                    showTip = false
                                }),
                                positive = DialogButtonBarAction(
                                    text = "我知道了",
                                    recommended = true,
                                    onClick = { showTip = false }
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}

/* ------------------------------ 全盘浏览（原生 COUI） ------------------------------ */

private data class BrowserRow(
    val isDir: Boolean,
    val lyric: Boolean,
    val id: String,
    val name: String,
    val uri: String,
    val artist: String,
    val album: String,
    val thumb: Bitmap?,
    val size: Long,
    val dirCount: Int,
    val fileCount: Int,
    /** 预计算的小写检索串，过滤时只做一次 contains。 */
    val searchText: String = ""
) {
    /** 副标题也预计算，避免每个可见项每帧拼接字符串。 */
    val summary: String by lazy {
        when {
            isDir -> "$dirCount 个文件夹 · $fileCount 个文件"
            lyric -> "歌词文件" + (if (size > 0) " · " + Util.humanSize(size) else "")
            else -> listOf(artist, album).filter { it.isNotBlank() }.joinToString(" · ")
        }
    }
}

private fun newBrowserRow(
    isDir: Boolean,
    lyric: Boolean,
    id: String,
    name: String,
    uri: String,
    artist: String,
    album: String,
    thumb: Bitmap?,
    size: Long,
    dirCount: Int,
    fileCount: Int
): BrowserRow = BrowserRow(
    isDir, lyric, id, name, uri, artist, album, thumb, size, dirCount, fileCount,
    (name + "\n" + artist + "\n" + album).lowercase()
)

@Composable
private fun BrowserPanel(
    searchState: TopAppBarSearchState,
    query: String,
    onOpenEditor: (String, String) -> Unit,
    onOpenLyric: (String, String) -> Unit,
    batchMode: Boolean,
    selected: Map<String, Boolean>,
    onToggle: (String) -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    val allFiles = Build.VERSION.SDK_INT < 30 || Environment.isExternalStorageManager()

    var stack by remember { mutableStateOf<List<File>>(emptyList()) }
    val rowsCache = remember { mutableStateMapOf<String, List<BrowserRow>>() }
    val loadingDirs = remember { mutableStateMapOf<String, Boolean>() }
    val hints = remember { mutableStateMapOf<String, String>() }
    var refreshTick by remember { mutableStateOf(0) }
    var navDir by remember { mutableStateOf(0) }
    val prefs = remember { Util.prefs(ctx) }

    var songs by remember { mutableStateOf<List<DeviceAudio.Item>>(emptyList()) }
    var mediaLoading by remember { mutableStateOf(true) }
    var mediaMsg by remember { mutableStateOf("") }
    var lastPrefsKey by remember { mutableStateOf(prefsKey(prefs)) }

    // 用户在「音乐库文件夹」里限定的目录；未选则扫描全部。
    val libRoots = remember(refreshTick) { LibraryDirs.roots(ctx) }
    val restricted = libRoots.isNotEmpty()
    // 限定了文件夹时直接列出所选目录内的歌曲（媒体库），不再进入目录浏览器；
    // 未限定且拥有全盘权限时才走文件浏览器。
    val useBrowser = allFiles && !restricted

    // 全盘搜索：在「所有文件」模式下递归扫描整个存储，搜索不再限定当前文件夹。
    var globalRows by remember { mutableStateOf<List<BrowserRow>>(emptyList()) }
    var globalScanning by remember { mutableStateOf(false) }

    val audioPerm = if (Build.VERSION.SDK_INT >= 33)
        Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    val mediaPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) loadSongs(ctx, scope) { items, msg -> songs = items; mediaMsg = msg; mediaLoading = false }
        else { mediaMsg = "需要「音乐和音频」权限才能列出歌曲"; mediaLoading = false }
    }

    fun buildStack(root: File, saved: String): List<File> {
        if (saved.isEmpty()) return listOf(root)
        val f = File(saved)
        if (!f.isDirectory) return listOf(root)
        val chain = mutableListOf<File>()
        var cur: File? = f
        while (cur != null && cur.absolutePath != root.absolutePath && chain.size < 64) {
            chain.add(cur)
            cur = cur.parentFile
        }
        chain.add(root)
        chain.reverse()
        return chain
    }

    fun persistDir() {
        prefs.edit().putString("browse_dir", stack.lastOrNull()?.absolutePath ?: "").apply()
    }

    /** 递归扫描整个存储下的音频 / 歌词文件，用于全盘搜索（不再只看当前文件夹）。 */
    fun scanAllFiles(root: File, out: MutableList<BrowserRow>, depth: Int) {
        if (depth > 8 || out.size >= 800) return
        val kids = root.listFiles() ?: return
        for (f in kids) {
            if (f.name.startsWith(".")) continue
            if (f.isDirectory) {
                scanAllFiles(f, out, depth + 1)
            } else {
                val lower = f.name.lowercase()
                val lyric = lower.endsWith(".lrc") || lower.endsWith(".txt")
                if (!lyric && !MusicLibrary.isAudio(f.name)) continue
                if (!LibraryDirs.accept(ctx, f)) continue
                var artist = ""
                var album = ""
                var thumb: Bitmap? = null
                if (!lyric) {
                    val e = MusicLibrary.readFile(f)
                    if (e != null) { artist = e.artist; album = e.album; thumb = e.thumb }
                }
                out.add(newBrowserRow(false, lyric, f.absolutePath, f.name, Uri.fromFile(f).toString(),
                    artist, album, thumb, f.length(), -1, -1))
            }
        }
    }

    fun loadDir(dir: File) {
        val key = dir.absolutePath
        loadingDirs[key] = true
        hints[key] = "正在读这个文件夹…"
        scope.launch(Dispatchers.IO) {
            val out = mutableListOf<BrowserRow>()
            try {
                val kids = dir.listFiles()
                if (kids != null) {
                    val isRootDir = stack.firstOrNull()?.absolutePath == dir.absolutePath
                    val rawDirs = kids.filter { !it.name.startsWith(".") && it.isDirectory() }
                    val dirs = if (restricted && isRootDir) {
                        rawDirs.filter { d -> libRoots.any { it.absolutePath == d.absolutePath } }
                    } else rawDirs
                    val files = kids.filter { !it.name.startsWith(".") && !it.isDirectory() && LibraryDirs.accept(ctx, it) }
                    for (d in dirs) {
                        val sub = d.listFiles()
                        var dc = 0
                        var fc = 0
                        if (sub != null) for (s in sub) {
                            if (!s.name.startsWith(".")) { if (s.isDirectory()) dc++ else fc++ }
                        }
                        out.add(newBrowserRow(true, false, d.absolutePath, d.name, "", "", "", null, -1, dc, fc))
                    }
                    for (f in files) {
                        val lower = f.name.lowercase()
                        val lyric = lower.endsWith(".lrc") || lower.endsWith(".txt")
                        if (!lyric && !MusicLibrary.isAudio(f.name)) continue
                        var artist = ""
                        var album = ""
                        var thumb: Bitmap? = null
                        if (!lyric) {
                            val e = MusicLibrary.readFile(f)
                            if (e != null) { artist = e.artist; album = e.album; thumb = e.thumb }
                        }
                        out.add(newBrowserRow(false, lyric, f.absolutePath, f.name, Uri.fromFile(f).toString(),
                            artist, album, thumb, f.length(), -1, -1))
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    loadingDirs[key] = false
                    if (stack.lastOrNull()?.absolutePath == key) hints[key] = "读不到这个文件夹，换个目录试试。"
                }
                return@launch
            }
            out.sortWith(compareBy({ !it.isDir }, { it.name.lowercase() }))
            withContext(Dispatchers.Main) {
                rowsCache[key] = out
                loadingDirs[key] = false
                if (stack.lastOrNull()?.absolutePath == key) hints[key] = if (out.isEmpty()) "这个文件夹是空的。" else ""
            }
        }
    }

    LaunchedEffect(useBrowser, refreshTick) {
        if (useBrowser) {
            if (stack.isEmpty()) {
                val defaultRoot = Environment.getExternalStorageDirectory() ?: File("/storage/emulated/0")
                stack = buildStack(defaultRoot, prefs.getString("browse_dir", "") ?: "")
            }
            loadDir(stack.last())
        } else {
            mediaLoading = true
            if (DeviceAudio.hasCache()) {
                songs = DeviceAudio.cache()
                mediaMsg = ""
                mediaLoading = false
            } else if (ContextCompat.checkSelfPermission(ctx, audioPerm) == PackageManager.PERMISSION_GRANTED) {
                loadSongs(ctx, scope) { items, msg -> songs = items; mediaMsg = msg; mediaLoading = false }
            } else mediaPermLauncher.launch(audioPerm)
        }
    }

    // 全盘扫描只在「开始搜索」时做一次，之后输入关键词只过滤已扫出的结果。
    // 之前 key 里带了 query，每敲一个字就把整个存储重新递归扫一遍，输入越多越卡。
    val needGlobalSearch = useBrowser && (searchState.isContentVisible || query.trim().isNotEmpty())
    LaunchedEffect(needGlobalSearch, useBrowser, refreshTick, restricted) {
        if (!useBrowser) return@LaunchedEffect
        if (!needGlobalSearch) {
            globalRows = emptyList()
            return@LaunchedEffect
        }
        if (globalScanning || globalRows.isNotEmpty()) return@LaunchedEffect
        globalScanning = true
        val out = withContext(Dispatchers.IO) {
            val list = mutableListOf<BrowserRow>()
            val searchRoots = if (restricted) libRoots else listOf(
                Environment.getExternalStorageDirectory() ?: File("/storage/emulated/0")
            )
            for (r in searchRoots) scanAllFiles(r, list, 0)
            list
        }
        globalRows = out
        globalScanning = false
    }

    // 仅当音乐库文件夹 / 短音频开关等相关偏好变化时才重扫；切后台、切 Tab 不重复搜索。
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val k = prefsKey(prefs)
                if (k != lastPrefsKey) {
                    lastPrefsKey = k
                    DeviceAudio.invalidate()
                    refreshTick++
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun refreshSongs() {
        DeviceAudio.invalidate()
        refreshTick++
    }

    fun enter(row: BrowserRow) {
        if (row.isDir) {
            navDir = 1
            val f = File(row.id)
            stack = stack + f
            persistDir()
            loadDir(f)
        } else if (row.lyric) onOpenLyric(row.uri, row.name)
        else onOpenEditor(row.uri, row.name)
    }

    fun up() {
        if (stack.size > 1) {
            navDir = -1
            stack = stack.dropLast(1)
            persistDir()
            loadDir(stack.last())
        }
    }

    val dirKey = stack.lastOrNull()?.absolutePath ?: ""
    val rows = rowsCache[dirKey] ?: emptyList()
    val isLoading = loadingDirs[dirKey] == true
    val q = remember(query) { query.trim().lowercase() }
    // 过滤只在这三份数据或关键词变化时算一次，重组（勾选、滚动、动画）时直接复用上次结果。
    val filteredRows = remember(rows, q) {
        if (q.isEmpty()) rows else rows.filter { it.searchText.contains(q) }
    }
    val filteredSongs = remember(songs, q) {
        if (q.isEmpty()) songs else songs.filter { it.searchText.contains(q) }
    }
    val filteredGlobal = remember(globalRows, q) {
        if (q.isEmpty()) globalRows else globalRows.filter { it.searchText.contains(q) }
    }

    val crumb = buildList { add("存储"); addAll(stack.map { it.name }) }.joinToString("  ›  ")
    val atRoot = stack.size <= 1

    if (searchState.isContentVisible) {
        PullToRefresh(
            isRefreshing = mediaLoading && !useBrowser,
            onRefresh = { if (!useBrowser) refreshSongs() },
            modifier = Modifier.topAppBarSearchContent(searchState)
        ) {
            Column(Modifier.fillMaxSize()) {
                if (useBrowser || !atRoot) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 4.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!atRoot && useBrowser) {
                            IconButton(onClick = { up() }) { Icon(imageVector = COUIIcons.Back, contentDescription = "上一级") }
                        }
                        Text(
                            if (useBrowser) crumb else "",
                            modifier = Modifier.weight(1f).padding(start = 8.dp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = COUITheme.textStyles.bodyS,
                            color = COUITheme.colorScheme.labelSecondary,
                            softWrap = false
                        )
                    }
                }
                if (useBrowser) {
                    Column(Modifier.weight(1f)) {
                        if (isLoading) {
                            LinearProgressIndicator(
                                progress = null,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
                            )
                        }
                        AnimatedContent(
                            targetState = dirKey,
                            transitionSpec = {
                                val dir = navDir
                                if (dir >= 0) {
                                    (slideInHorizontally { it } + fadeIn()) togetherWith
                                        (slideOutHorizontally { -it / 3 } + fadeOut())
                                } else {
                                    (slideInHorizontally { -it } + fadeIn()) togetherWith
                                        (slideOutHorizontally { it / 3 } + fadeOut())
                                }
                            },
                            label = "dir"
                        ) { key ->
                            val r = rowsCache[key] ?: emptyList()
                            val loadingThis = loadingDirs[key] == true
                            val filtered = remember(r, q) {
                                if (q.isEmpty()) r else r.filter { it.searchText.contains(q) }
                            }
                            when {
                                loadingThis && r.isEmpty() -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                                    Card { BasicComponent(title = "正在读这个文件夹…", summary = "") }
                                }
                                filtered.isEmpty() -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                                    Card {
                                        BasicComponent(
                                            title = (hints[key] ?: "").ifEmpty { "暂无文件" },
                                            summary = ""
                                        )
                                    }
                                }
                                else -> LazyColumn(
                                    Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp)
                                ) {
                                    items(filtered, key = { it.id }, contentType = { "browser" }) { row ->
                                        // 每行自己订阅自己的勾选状态：勾一行只重画这一行。
                                        val isSel by remember(row.id) {
                                            derivedStateOf { selected.containsKey(row.uri) }
                                        }
                                        BrowserRowCard(row, batchMode, isSel, { onToggle(row.uri) }) { enter(row) }
                                        Spacer(Modifier.height(10.dp))
                                    }
                                }
                            }
                        }
                    }
                } else {
                    SongList(songs, mediaLoading, mediaMsg, onOpenEditor, Modifier.weight(1f), batchMode, selected, onToggle)
                }
            }
        }
    }
    if (searchState.isResultsVisible) {
        if (useBrowser) {
            when {
                globalScanning && filteredGlobal.isEmpty() -> Box(
                    Modifier.topAppBarSearchResults(searchState).fillMaxSize(),
                    Alignment.Center
                ) { Card { BasicComponent(title = "正在全盘搜索…", summary = "") } }
                filteredGlobal.isEmpty() -> Box(
                    Modifier.topAppBarSearchResults(searchState).fillMaxSize(),
                    Alignment.Center
                ) { Card { BasicComponent(title = "未找到与此名称相关的文件", summary = "") } }
                else -> LazyColumn(
                    Modifier.topAppBarSearchResults(searchState),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp)
                ) {
                    items(filteredGlobal, key = { it.id }, contentType = { "browser" }) { row ->
                        val isSel by remember(row.id) {
                            derivedStateOf { selected.containsKey(row.uri) }
                        }
                        BrowserRowCard(row, batchMode, isSel, { onToggle(row.uri) }) { enter(row) }
                    }
                }
            }
        } else {
            SongList(
                filteredSongs, mediaLoading,
                if (filteredSongs.isEmpty() && query.isNotBlank()) "未找到与此名称相关的文件" else mediaMsg,
                onOpenEditor, Modifier.topAppBarSearchResults(searchState), batchMode, selected, onToggle
            )
        }
    }
}

@Composable
private fun BrowserRowCard(
    row: BrowserRow,
    batchMode: Boolean,
    selected: Boolean,
    onToggle: () -> Unit,
    onClick: () -> Unit
) {
    Card {
        BasicComponent(
            title = row.name,
            // summary 在 BrowserRow 里预计算（lazy），列表滚动时不再逐项拼字符串。
            summary = row.summary,
            startAction = {
                if (batchMode && !row.isDir) {
                    Box(
                        Modifier.size(48.dp).clip(RoundedCornerShape(12.dp))
                            .background(COUITheme.colorScheme.backgroundWithCard),
                        Alignment.Center
                    ) {
                        Icon(
                            imageVector = CheckFill,
                            contentDescription = null,
                            tint = if (selected) COUITheme.colorScheme.primary
                            else COUITheme.colorScheme.labelSecondaryVariant
                        )
                    }
                } else if (row.isDir) {
                    Box(
                        Modifier.size(48.dp).clip(RoundedCornerShape(12.dp))
                            .background(COUITheme.colorScheme.backgroundWithCard),
                        Alignment.Center
                    ) { Icon(imageVector = COUIIcons.Folder, contentDescription = null) }
                } else {
                    CoverThumb(row.thumb)
                }
            },
            onClick = { if (batchMode && !row.isDir) onToggle() else onClick() }
        )
    }
}

/** 影响歌曲扫描结果的偏好快照；变化时才需要重扫。 */
private fun prefsKey(prefs: android.content.SharedPreferences): String =
    "${prefs.getString("lib_dirs", "")}|${prefs.getBoolean("skip_short", true)}"

private fun loadSongs(
    ctx: android.content.Context,
    scope: CoroutineScope,
    done: (List<DeviceAudio.Item>, String) -> Unit
) {
    DeviceAudio.scan(ctx, object : DeviceAudio.Listener {
        override fun onItem(it: DeviceAudio.Item) { }
        override fun onDone(total: Int) {
            scope.launch(Dispatchers.Main) {
                done(DeviceAudio.cache(), if (total == 0) "没找到时长超过 1 分钟的音乐文件" else "")
            }
        }
        override fun onError(e: Exception) {
            scope.launch(Dispatchers.Main) { done(emptyList(), "读取媒体库失败：" + e.javaClass.simpleName) }
        }
    })
}

@Composable
private fun SongList(
    songs: List<DeviceAudio.Item>,
    loading: Boolean,
    message: String,
    onOpenEditor: (String, String) -> Unit,
    modifier: Modifier = Modifier,
    batchMode: Boolean = false,
    selected: Map<String, Boolean> = emptyMap(),
    onToggle: (String) -> Unit = {}
) {
    if (songs.isEmpty()) {
        Box(modifier.fillMaxSize(), Alignment.Center) {
            Card {
                BasicComponent(
                    title = if (loading) "正在扫描歌曲…" else message.ifEmpty { "暂无歌曲" },
                    summary = ""
                )
            }
        }
        return
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp)
    ) {
        items(songs, key = { it.uri }, contentType = { "song" }) { song ->
            // 只订阅自己这一行的勾选状态：批量勾选时不必让整屏歌曲一起重组。
            val isSel by remember(song.uri) { derivedStateOf { selected.containsKey(song.uri) } }
            SongRow(song, batchMode, isSel, onToggle, onOpenEditor)
            Spacer(Modifier.height(10.dp))
        }
    }
}

/** 单行歌曲卡片：入参全是值类型，Compose 可跳过未变化的重组。 */
@Composable
private fun SongRow(
    song: DeviceAudio.Item,
    batchMode: Boolean,
    isSel: Boolean,
    onToggle: (String) -> Unit,
    onOpenEditor: (String, String) -> Unit
) {
    val title = remember(song) { song.title.ifEmpty { song.name } }
    val summary = remember(song) { songSummary(song) }
    Card {
        BasicComponent(
            title = title,
            summary = summary,
            startAction = {
                if (batchMode) {
                    Box(
                        Modifier.size(48.dp).clip(RoundedCornerShape(12.dp))
                            .background(COUITheme.colorScheme.backgroundWithCard),
                        Alignment.Center
                    ) {
                        Icon(
                            imageVector = CheckFill,
                            contentDescription = null,
                            tint = if (isSel) COUITheme.colorScheme.primary
                            else COUITheme.colorScheme.labelSecondaryVariant
                        )
                    }
                } else {
                    CoverThumb(song.thumb)
                }
            },
            onClick = { if (batchMode) onToggle(song.uri) else onOpenEditor(song.uri, song.name) }
        )
    }
}

private fun songSummary(it: DeviceAudio.Item): String {
    val parts = listOf(it.artist, it.album).filter { it.isNotBlank() }
    return if (parts.isEmpty()) "" else parts.joinToString(" · ")
}

@Composable
private fun CoverThumb(thumb: Bitmap?) {
    // asImageBitmap() 会新建一层包装；按 Bitmap 记住，滚动复用时不重复创建。
    val image = remember(thumb) { thumb?.asImageBitmap() }
    Box(
        Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(COUITheme.colorScheme.backgroundWithCard),
        Alignment.Center
    ) {
        if (image != null) {
            Image(
                bitmap = image,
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
}

/* ------------------------------ 批量编辑 ------------------------------ */

@Composable
private fun BatchEditDialog(
    uris: List<String>,
    onDone: () -> Unit,
    onDismiss: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf("") }
    var artist by remember { mutableStateOf("") }
    var album by remember { mutableStateOf("") }
    var year by remember { mutableStateOf("") }
    var track by remember { mutableStateOf("") }
    var applying by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onDismiss) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState())) {
                Text(
                    "批量编辑标签",
                    style = COUITheme.textStyles.bodyM,
                    color = COUITheme.colorScheme.labelPrimary
                )
                Text(
                    "共 ${uris.size} 首 · 留空的字段保持不变",
                    style = COUITheme.textStyles.bodyXS,
                    color = COUITheme.colorScheme.labelSecondary
                )
                Spacer(Modifier.height(10.dp))
                BatchField("标题", title) { title = it }
                BatchField("歌手", artist) { artist = it }
                BatchField("专辑", album) { album = it }
                BatchField("年份", year) { year = it }
                BatchField("音轨", track) { track = it }
                Spacer(Modifier.height(12.dp))
                DialogButtonBar(
                    negative = DialogButtonBarAction(text = "取消", onClick = onDismiss),
                    positive = DialogButtonBarAction(
                        text = "应用",
                        enabled = !applying,
                        recommended = true,
                        onClick = {
                            applying = true
                            scope.launch(Dispatchers.IO) {
                                val res = BatchTag.apply(ctx, uris, title, artist, album, year, track)
                                withContext(Dispatchers.Main) {
                                    applying = false
                                    android.widget.Toast.makeText(
                                        ctx, "成功 ${res[0]} 首，失败 ${res[1]} 首",
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                    onDone()
                                }
                            }
                        }
                    )
                )
            }
        }
    }
}

@Composable
private fun BatchField(label: String, value: String, onChange: (String) -> Unit) {
    Card(Modifier.padding(vertical = 4.dp)) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text(
                label,
                style = COUITheme.textStyles.bodyXS,
                color = COUITheme.colorScheme.labelSecondaryVariant
            )
            TextField(
                value = value,
                onValueChange = onChange,
                label = "未填写",
                backgroundMode = TextFieldMode.None,
                singleLine = true,
                textStyle = COUITheme.textStyles.bodyM,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/* ------------------------------ 艺术家面板 ------------------------------ */

private data class ArtistAgg(
    val name: String,
    val albumCount: Int,
    val songCount: Int,
    val thumb: Bitmap?,
    val songs: List<DeviceAudio.Item>
)

@Composable
private fun ArtistsPanel(
    onOpenEditor: (String, String) -> Unit,
    onOpenHistory: () -> Unit
) {
    val ctx = LocalContext.current
    var artists by remember { mutableStateOf<List<ArtistAgg>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var selected by remember { mutableStateOf<ArtistAgg?>(null) }

    LaunchedEffect(Unit) {
        fun apply(songs: List<DeviceAudio.Item>) {
            // 一首歌可能挂多个歌手（「陈慧娴/黎明」「罗大佑&蒋志光」），拆开分别归到各自名下
            val groups = LinkedHashMap<String, MutableList<DeviceAudio.Item>>()
            for (song in songs) {
                for (name in ArtistNames.split(song.artist)) {
                    groups.getOrPut(name) { mutableListOf() }.add(song)
                }
            }
            val coll = java.text.Collator.getInstance(java.util.Locale.CHINA)
            artists = groups.map { (name, list) ->
                ArtistAgg(
                    name = name,
                    albumCount = list.map { it.album }.distinct().size,
                    songCount = list.size,
                    thumb = list.firstOrNull { it.thumb != null }?.thumb ?: list.firstOrNull()?.thumb,
                    songs = list
                )
            }.sortedWith(Comparator { a, b -> coll.compare(a.name, b.name) })
            loading = false
        }
        val cached = DeviceAudio.cache()
        if (cached.isNotEmpty()) {
            apply(cached)
        } else {
            DeviceAudio.scan(ctx, object : DeviceAudio.Listener {
                override fun onItem(it: DeviceAudio.Item) { }
                override fun onDone(total: Int) { apply(DeviceAudio.cache()) }
                override fun onError(e: Exception) { loading = false }
            })
        }
    }

    val current = selected
    val panelPadding = PaddingValues(horizontal = 20.dp, vertical = 22.dp)
    if (current == null) {
        // 歌手可能有上千个，改成按需组合（原来一次性 forEach 全部组合，滚动会明显掉帧）。
        LazyColumn(Modifier.fillMaxSize(), contentPadding = panelPadding) {
            item {
                PanelHeader("艺术家", "按歌手聚合本地歌曲，点进查看该歌手的曲目。")
                Spacer(Modifier.height(18.dp))
                Card {
                    BasicComponent(title = "标签历史", onClick = onOpenHistory)
                }
                Spacer(Modifier.height(20.dp))
            }
            when {
                loading -> item { PanelEmpty("正在读取艺术家…") }
                artists.isEmpty() -> item { PanelEmpty("还没有可识别的艺术家，先在「歌曲」页添加音乐。") }
                else -> items(artists, key = { it.name }, contentType = { "artist" }) { a ->
                    Card {
                        BasicComponent(
                            title = a.name,
                            summary = "${a.albumCount} 张专辑，${a.songCount} 首",
                            startAction = { CoverThumb(a.thumb) },
                            onClick = { selected = a }
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                }
            }
        }
    } else {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = panelPadding) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { selected = null }) {
                        Icon(COUIIcons.Back, contentDescription = "返回")
                    }
                    Spacer(Modifier.size(8.dp))
                    Column {
                        Text(current.name, style = COUITheme.textStyles.headlineXS)
                        Spacer(Modifier.height(3.dp))
                        Text(
                            "${current.albumCount} 张专辑，${current.songCount} 首",
                            style = COUITheme.textStyles.bodyM,
                            color = COUITheme.colorScheme.labelSecondary
                        )
                    }
                }
                Spacer(Modifier.height(18.dp))
            }
            items(current.songs, key = { it.uri }, contentType = { "song" }) { s ->
                SongRow(s, false, false, {}, onOpenEditor)
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

/* ------------------------------ 歌词面板 ------------------------------ */

@Composable
private fun LyricsPanel(
    onOpenLyric: (String, String) -> Unit,
    onNewLyric: () -> Unit,
    onOpenHistory: () -> Unit
) {
    val ctx = LocalContext.current
    var recents by remember { mutableStateOf<List<RecentStore.Item>>(emptyList()) }
    LaunchedEffect(Unit) { recents = RecentStore.load(ctx) }
    val lyricRecents = recents.filter { it.kind == 1 }

    val pickLrc = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        val name = Util.queryName(ctx, uri)
        onOpenLyric(uri.toString(), name.ifEmpty { "未命名.lrc" })
    }

    PanelScroll {
        PanelHeader(
            title = "歌词编辑",
            desc = "打开或新建 .lrc 时间轴歌词：打轴、整体偏移校准、整理空行、导入导出。"
        )
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = onNewLyric,
                colors = ButtonDefaults.buttonColorsPrimary(),
                modifier = Modifier.weight(1f)
            ) { Text("新建歌词") }
            Button(
                onClick = { pickLrc.launch(arrayOf("*/*")) },
                colors = ButtonDefaults.buttonColors(),
                modifier = Modifier.weight(1f)
            ) { Text("打开 .lrc") }
        }
        Spacer(Modifier.height(18.dp))
        Card {
            BasicComponent(
                title = "标签历史",
                onClick = onOpenHistory
            )
        }
        Spacer(Modifier.height(26.dp))
        PanelSectionTitle("最近歌词")
        if (lyricRecents.isEmpty()) {
            PanelEmpty("还没有打开过歌词文件。")
        } else {
            lyricRecents.forEach { it ->
                Card {
                    BasicComponent(
                        title = it.name.ifEmpty { "未命名" },
                        summary = "歌词 · " + Util.friendlyTime(it.time),
                        onClick = { onOpenLyric(it.uri, it.name) }
                    )
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

/* ------------------------------ 转换面板（原生） ------------------------------ */

@Composable
private fun ConvertPanel(onOpenEditor: (String, String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var srcUri by remember { mutableStateOf<Uri?>(null) }
    var srcName by remember { mutableStateOf("还没选文件") }
    var srcInfo by remember { mutableStateOf("点下面的「选择文件」，挑一个 m4a / mp4 / aac") }
    var info by remember { mutableStateOf<Mp4ToFlac.Info?>(null) }
    var working by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0) }
    var status by remember { mutableStateOf("等待开始") }
    var outFile by remember { mutableStateOf<File?>(null) }
    var resultText by remember { mutableStateOf("") }
    var outFormat by remember { mutableStateOf("flac") }
    val cancelRef = remember { AtomicBoolean(false) }

    fun toast(s: String) {
        android.widget.Toast.makeText(ctx, s, android.widget.Toast.LENGTH_SHORT).show()
    }

    fun formatInfo(i: Mp4ToFlac.Info): String {
        val sb = StringBuilder()
        if (i.sampleRate > 0) {
            if (i.sampleRate % 1000 == 0) sb.append(i.sampleRate / 1000f).append(" kHz")
            else sb.append(i.sampleRate).append(" Hz")
        }
        if (i.channels > 0) sb.append(" · ").append(i.channels).append(" 声道")
        if (i.durationMs > 0) {
            val sec = i.durationMs / 1000
            sb.append(" · ").append(sec / 60).append(":").append(String.format("%02d", sec % 60))
        }
        if (i.title.isNotEmpty() || i.artist.isNotEmpty()) {
            sb.append("\n标签：").append(i.title)
            if (i.artist.isNotEmpty()) sb.append(" — ").append(i.artist)
        }
        return sb.toString().trim()
    }

    fun runConvert() {
        val source = srcUri ?: return
        working = true
        cancelRef.set(false)
        progress = 0
        status = "准备中…"
        outFile = null
        resultText = ""
        scope.launch(Dispatchers.IO) {
            var out: File? = null
            var err: String?
            try {
                out = if (outFormat == "mp3") Mp4ToMp3.targetFor(ctx, source)
                else Mp4ToFlac.targetFor(ctx, source)
                err = if (outFormat == "mp3") {
                    Mp4ToMp3.convert(ctx, source, out,
                        object : Mp4ToMp3.Progress {
                            override fun onProgress(percent: Int, note: String) {
                                scope.launch(Dispatchers.Main) {
                                    if (working) { progress = percent; status = note }
                                }
                            }
                        }, cancelRef)
                } else {
                    Mp4ToFlac.convert(ctx, source, out,
                        object : Mp4ToFlac.Progress {
                            override fun onProgress(percent: Int, note: String) {
                                scope.launch(Dispatchers.Main) {
                                    if (working) { progress = percent; status = note }
                                }
                            }
                        }, cancelRef)
                }
            } catch (e: Exception) {
                err = "转换失败：" + e.javaClass.simpleName
            }
            withContext(Dispatchers.Main) {
                working = false
                when {
                    err == null && out != null -> {
                        outFile = out
                        progress = 100
                        status = "转换完成 · " + Util.humanSize(out.length())
                        resultText = "已保存到：\n" + out.absolutePath
                    }
                    "已取消" == err -> { status = "已取消，没有留下残文件"; progress = 0 }
                    else -> { status = err ?: "转换失败"; progress = 0 }
                }
            }
        }
    }

    val writePerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) runConvert() else status = "没有写入权限，无法保存 FLAC"
    }

    fun start() {
        if (working) { cancelRef.set(true); return }
        val u = srcUri ?: run { toast("先选一个文件"); return }
        if (info == null || !info!!.aac) { toast("这个文件不是 AAC 编码，不能转换"); return }
        if (outFormat == "mp3" && !Mp4ToMp3.encoderAvailable(info!!.sampleRate, info!!.channels)) {
            toast("当前设备不支持 MP3 编码（缺少系统 MP3 编码器）")
            return
        }
        if (Build.VERSION.SDK_INT in 23..28) {
            if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
                writePerm.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                return
            }
        }
        runConvert()
    }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        srcUri = uri
        outFile = null
        info = null
        progress = 0
        resultText = ""
        status = "正在读文件信息…"
        srcName = Util.queryName(ctx, uri)
        scope.launch(Dispatchers.IO) {
            var i: Mp4ToFlac.Info? = null
            var err: String? = null
            try { i = Mp4ToFlac.probe(ctx, uri) } catch (e: Exception) { err = e.javaClass.simpleName }
            withContext(Dispatchers.Main) {
                info = i
                when {
                    err != null -> {
                        srcInfo = ""
                        status = "读取文件信息失败：$err"
                    }
                    i == null -> {
                        srcInfo = ""
                        status = "读不出音频信息——这个文件可能不是 AAC 音频，或者已经损坏"
                    }
                    i.aac -> { srcInfo = formatInfo(i); status = "可以开始转换" }
                    else -> {
                        srcInfo = formatInfo(i)
                        status = "不支持：" + Mp4ToFlac.friendlyCodec(i.codec) + "，只能转 AAC 编码的 m4a/mp4/aac"
                    }
                }
            }
        }
    }

    PanelScroll {
        PanelHeader(
            title = "文件转换",
            desc = "AAC 编码的 m4a / mp4 / aac 可转为无损 FLAC，或压缩为 MP3，标签和封面会一起带过去，原文件不动。"
        )
        Spacer(Modifier.height(18.dp))
        Card {
            Column(Modifier.padding(16.dp)) {
                PanelSectionTitle("源文件")
                Spacer(Modifier.height(8.dp))
                Text(srcName, style = COUITheme.textStyles.bodyL)
                if (srcInfo.isNotEmpty()) {
                    Spacer(Modifier.height(5.dp))
                    Text(srcInfo, style = COUITheme.textStyles.bodyM, color = COUITheme.colorScheme.labelSecondary)
                }
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    FormatChip("FLAC", outFormat == "flac") { outFormat = "flac" }
                    FormatChip("MP3", outFormat == "mp3") { outFormat = "mp3" }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { pick.launch(arrayOf("audio/*", "video/mp4", "application/mp4")) },
                        colors = ButtonDefaults.buttonColors(),
                        modifier = Modifier.weight(1f)
                    ) { Text("选择文件") }
                    Button(
                        onClick = { start() },
                        colors = ButtonDefaults.buttonColorsPrimary(),
                        modifier = Modifier.weight(1f)
                    ) { Text(if (working) "取消" else "开始转换") }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Card {
            Column(Modifier.padding(16.dp)) {
                Text(status, style = COUITheme.textStyles.bodyM)
                Spacer(Modifier.height(10.dp))
                ConvertProgress(progress)
                if (resultText.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Text(resultText, style = COUITheme.textStyles.bodyM, color = COUITheme.colorScheme.labelSecondary)
                }
                if (outFile != null) {
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = {
                            val f = outFile ?: return@Button
                            onOpenEditor(Uri.fromFile(f).toString(), f.name)
                        },
                        colors = ButtonDefaults.buttonColors(),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(if (outFormat == "mp3") "编辑这个 MP3" else "编辑这个 FLAC") }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(
            "说明：转出的文件放在原文件旁边（放不进去就放 Music 目录），不会改动原文件。\n" +
                "FLAC 走本应用自带的无损编码，音质与原文件一致；MP3 依赖设备系统的 MP3 编码器，若设备不支持会给出提示。\n" +
                "转换中可以点同一颗按钮取消。",
            style = COUITheme.textStyles.bodyM,
            color = COUITheme.colorScheme.labelSecondaryVariant
        )
    }
}

@Composable
private fun FormatChip(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) COUITheme.colorScheme.primary
            else COUITheme.colorScheme.backgroundWithCard)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Text(
            text,
            style = COUITheme.textStyles.bodyM,
            color = if (selected) Color.White else COUITheme.colorScheme.labelPrimary
        )
    }
}

@Composable
private fun ConvertProgress(percent: Int) {
    val pct = (percent.coerceIn(0, 100)) / 100f
    Box(
        Modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(COUITheme.colorScheme.backgroundWithCard)
    ) {
        Box(
            Modifier
                .fillMaxWidth(pct)
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(COUITheme.colorScheme.primary)
        )
    }
}

/* ------------------------------ 面板通用件 ------------------------------ */

@Composable
private fun PanelScroll(content: @Composable () -> Unit) {
    androidx.compose.foundation.layout.Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 22.dp),
        content = { content() }
    )
}

@Composable
private fun PanelHeader(title: String, desc: String) {
    Text(title, style = COUITheme.textStyles.headlineXS)
    Spacer(Modifier.height(8.dp))
    Text(desc, style = COUITheme.textStyles.bodyM, color = COUITheme.colorScheme.labelSecondary)
}

@Composable
private fun PanelSectionTitle(text: String) {
    Text(text, style = COUITheme.textStyles.bodyL)
}

@Composable
private fun PanelEmpty(text: String) {
    Spacer(Modifier.height(10.dp))
    Text(text, style = COUITheme.textStyles.bodyM, color = COUITheme.colorScheme.labelSecondary)
}
