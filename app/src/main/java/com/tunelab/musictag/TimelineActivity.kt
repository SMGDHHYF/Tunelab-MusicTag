package com.tunelab.musictag

import android.app.Activity
import android.content.Intent
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.navigationevent.compose.rememberNavigationEventDispatcherOwner
import io.github.suqi8.coui.kmp.basic.Button
import io.github.suqi8.coui.kmp.basic.ButtonDefaults
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.Scaffold
import io.github.suqi8.coui.kmp.basic.Slider
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.basic.TextField
import io.github.suqi8.coui.kmp.basic.TextFieldMode
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.Pause
import io.github.suqi8.coui.kmp.icon.extended.Play
import io.github.suqi8.coui.kmp.layout.DialogButtonBar
import io.github.suqi8.coui.kmp.layout.DialogButtonBarAction
import io.github.suqi8.coui.kmp.theme.COUITheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 逐句打轴 + 滚动歌词：每句可以微调时间、记当前时间、从该句播放（Compose + COUI，结构对齐旧版）。 */
class TimelineActivity : ComponentActivity() {

    companion object {
        const val EXTRA_LYRICS = "lyrics"
        const val EXTRA_RESULT = "lyrics_result"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val data = intent.data
        val n = intent.getStringExtra("name")
        val name = if (n.isNullOrEmpty()) {
            if (data != null) Util.queryName(this, data) else ""
        } else n
        val lyricsText = intent.getStringExtra(EXTRA_LYRICS)
        setContent {
            val owner = rememberNavigationEventDispatcherOwner(parent = null)
            CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides owner) {
                val controller = rememberAppThemeController()
                COUITheme(controller = controller) {
                    TimelineScreen(uri = data, name = name, lyricsText = lyricsText)
                }
            }
        }
    }
}

@Composable
private fun TimelineScreen(uri: Uri?, name: String, lyricsText: String?) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    val lines = remember { mutableStateListOf<LrcUtil.Line>() }
    var version by remember { mutableStateOf(0) }
    var headerText by remember { mutableStateOf("") }
    var currentRow by remember { mutableStateOf(-1) }
    var follow by remember { mutableStateOf(true) }
    var editIndex by remember { mutableStateOf(-1) }
    var editText by remember { mutableStateOf("") }
    var warnedWords by remember { mutableStateOf(false) }
    var wordMode by remember { mutableStateOf(false) }

    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var prepared by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    var seekF by remember { mutableStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    var timeCur by remember { mutableStateOf("--:--") }
    var timeTotal by remember { mutableStateOf("--:--") }

    val listState = rememberLazyListState()

    fun toast(s: String) = Toast.makeText(ctx, s, Toast.LENGTH_SHORT).show()

    fun refreshHeader() {
        val base = if (name.isEmpty()) "未命名" else Util.baseName(name)
        var wordLines = 0
        for (l in lines) if (l.hasWords()) wordLines++
        headerText = if (wordLines > 0) "$base · 逐字 $wordLines/${lines.size} 句" else base
    }

    fun renderLines(text: String) {
        lines.clear()
        lines.addAll(LrcUtil.parseLines(text))
        version++
        currentRow = -1
        refreshHeader()
    }

    fun loadLyricsFromFile() {
        val u = uri ?: return
        scope.launch(Dispatchers.IO) {
            var text = ""
            try {
                val input = ctx.contentResolver.openInputStream(u) ?: throw java.io.IOException("no stream")
                val data = Util.readAll(input)
                input.close()
                text = if (FlacTag.looksLikeFlac(data)) {
                    FlacTag.parse(data)?.lyrics ?: ""
                } else {
                    Id3Tag.parse(data).lyrics ?: ""
                }
            } catch (_: Exception) { }
            val t = text
            withContext(Dispatchers.Main) {
                if (t.isBlank()) {
                    lines.clear(); version++; refreshHeader()
                } else {
                    renderLines(t)
                }
            }
        }
    }

    fun releasePlayer() {
        prepared = false
        playing = false
        player?.let { try { it.release() } catch (_: Exception) { } }
        player = null
    }

    fun preparePlayer() {
        releasePlayer()
        val u = uri ?: return
        try {
            val mp = MediaPlayer()
            mp.setDataSource(ctx, u)
            mp.setOnPreparedListener {
                prepared = true
                timeTotal = LrcUtil.shortTime(it.duration.toLong())
            }
            mp.setOnCompletionListener { playing = false }
            mp.setOnErrorListener { _, _, _ ->
                prepared = false
                toast("这个文件放不出来，仍然可以手动改时间")
                true
            }
            mp.prepareAsync()
            player = mp
        } catch (_: Exception) {
            prepared = false
        }
    }

    fun position(): Int {
        val p = player
        return if (p != null && prepared) {
            try { p.currentPosition } catch (_: Exception) { 0 }
        } else 0
    }

    fun togglePlay() {
        val p = player
        if (p == null || !prepared) {
            toast(if (uri == null) "没有音频文件" else "正在准备播放…")
            return
        }
        try {
            if (p.isPlaying) {
                p.pause(); playing = false
            } else {
                p.start(); playing = true
            }
        } catch (_: Exception) { toast("播放失败") }
    }

    fun updateHighlight(pos: Int) {
        var found = -1
        var best = -1L
        for (i in lines.indices) {
            val l = lines[i]
            if (l.hasTime() && l.time <= pos.toLong() && l.time >= best) {
                best = l.time
                found = i
            }
        }
        if (found == currentRow) return
        currentRow = found
        if (found >= 0 && found < lines.size && follow && !listState.isScrollInProgress) {
            scope.launch { listState.animateScrollToItem(found) }
        }
    }

    fun seekBy(delta: Int) {
        val p = player
        if (p == null || !prepared) return
        val target = maxOf(0, minOf(p.duration, p.currentPosition + delta))
        p.seekTo(target)
        timeCur = LrcUtil.shortTime(target.toLong())
        updateHighlight(target)
    }

    fun nudgeUp(i: Int) {
        if (wordMode) return // 逐字模式下不允许调整整句时间
        val line = lines[i]
        if (!line.hasTime()) {
            line.time = position().toLong()
            toast("记在 " + LrcUtil.formatTime(line.time))
        } else {
            LrcUtil.shiftLine(line, 10L)
        }
        version++
        refreshHeader()
    }

    fun nudgeDown(i: Int) {
        if (wordMode) return // 逐字模式下不允许调整整句时间
        val line = lines[i]
        if (!line.hasTime()) return
        LrcUtil.shiftLine(line, -10L)
        version++
        refreshHeader()
    }

    fun stamp(i: Int) {
        if (uri == null) {
            toast("没有音频，先微调时间")
            return
        }
        val pos = position().toLong()
        val line = lines[i]
        if (line.hasTime() && line.hasWords()) {
            LrcUtil.shiftLine(line, pos - line.time)
        } else {
            line.time = pos
        }
        version++
        refreshHeader()
        toast("第 " + (i + 1) + " 句记在 " + LrcUtil.formatTime(line.time))
    }

    /** 进入逐字模式：把一句文字拆成单个字的时间片，未记时的字 time = -1。 */
    fun ensureWords(line: LrcUtil.Line) {
        if (line.words.isEmpty() && line.text.isNotEmpty()) {
            line.text.forEach { ch ->
                line.words.add(LrcUtil.Word(-1, ch.toString()))
            }
        }
    }

    /** 逐字记时：给第 i 句的第 wi 个字记下当前播放时间，首字时间同时作为整句时间。 */
    fun stampChar(i: Int, wi: Int) {
        if (uri == null) {
            toast("没有音频，先微调时间")
            return
        }
        val line = lines[i]
        val hadWords = line.hasWords()
        ensureWords(line)
        val pos = position().toLong()
        if (wi in line.words.indices) {
            line.words[wi].time = pos
            if (wi == 0 && !line.hasTime()) line.time = pos // 仅在整句没时间时，用首字时间兜底，不改已有整句时间
            version++
            if (!hadWords) refreshHeader()
        }
    }

    /** 清空一句的逐字时间。 */
    fun clearWords(i: Int) {
        lines[i].words.clear()
        version++
        refreshHeader()
    }

    /** 逐字模式下点 ＋：记下当前还没记时的第一个字；都记完了跳到下一句，不改整句时间。 */
    fun stampNextChar(i: Int) {
        if (uri == null) {
            toast("没有音频，先微调时间")
            return
        }
        val line = lines[i]
        val hadWords = line.hasWords()
        ensureWords(line)
        val pos = position().toLong()
        val next = line.words.indexOfFirst { it.time < 0 }
        if (next >= 0) {
            line.words[next].time = pos
            if (next == 0 && !line.hasTime()) line.time = pos // 仅在整句没时间时用首字时间兜底
            version++
            if (!hadWords) refreshHeader()
        } else {
            // 一句字都记完：不改整句时间、不平移；跳到下一句继续打轴。
            version++
            if (i + 1 < lines.size) {
                currentRow = i + 1
                scope.launch { listState.animateScrollToItem(i + 1) }
            }
        }
    }

    fun playRow(i: Int) {
        val p = player
        if (p == null || !prepared) {
            toast("音频还没准备好")
            return
        }
        val line = lines[i]
        p.seekTo((if (line.hasTime()) line.time else 0L).toInt())
        p.start()
        playing = true
    }

    fun openEdit(i: Int) {
        editText = lines[i].text
        editIndex = i
    }

    fun applyBack() {
        val data = Intent()
        data.putExtra(TimelineActivity.EXTRA_RESULT, LrcUtil.buildLines(lines))
        (ctx as? Activity)?.let {
            it.setResult(Activity.RESULT_OK, data)
            it.finish()
        }
    }

    LaunchedEffect(Unit) {
        if (!lyricsText.isNullOrBlank()) renderLines(lyricsText)
        else if (uri != null) loadLyricsFromFile()
        if (uri != null) preparePlayer()
    }

    LaunchedEffect(Unit) {
        while (isActive) {
            val p = player
            if (p != null && prepared && !dragging) {
                try {
                    val pos = p.currentPosition
                    val dur = p.duration
                    if (dur > 0) {
                        seekF = pos * 1000f / dur
                        timeCur = LrcUtil.shortTime(pos.toLong())
                        updateHighlight(pos)
                    }
                } catch (_: Exception) { }
            }
            delay(250)
        }
    }

    DisposableEffect(Unit) {
        onDispose { releasePlayer() }
    }

    Scaffold(
        topBar = {
            CouiTopBar(
                title = "逐句歌词",
                onBack = { (ctx as? Activity)?.finish() },
                actions = {
                    Button(
                        onClick = { applyBack() },
                        colors = ButtonDefaults.buttonColorsPrimary(),
                        modifier = Modifier.height(34.dp)
                    ) { Text("应用") }
                }
            )
        }
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TogglePill(if (wordMode) "逐字 开" else "逐字 关", wordMode) { wordMode = !wordMode }
                TogglePill(if (follow) "滚动 开" else "滚动 关", follow) { follow = !follow }
            }

            if (wordMode) {
                Card(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text("逐字（滚动）歌词怎么做", style = COUITheme.textStyles.bodyL, color = COUITheme.colorScheme.primary)
                        Text("① 先点下方 ▶ 播放按钮，跟着演唱走", style = COUITheme.textStyles.bodyXS, color = COUITheme.colorScheme.labelSecondary)
                        Text("② 听到要唱的那个字，点一下对应的字，或按该句右侧 ＋ 给下一个字记时", style = COUITheme.textStyles.bodyXS, color = COUITheme.colorScheme.labelSecondary)
                        Text("③ 蓝底蓝字是已记时；灰字蓝圈是下一个待记字；灰色是还没轮到", style = COUITheme.textStyles.bodyXS, color = COUITheme.colorScheme.labelSecondary)
                        Text("④ 一句记完再按 ＋ 跳到下一句；右上「应用」带回编辑页；逐字模式下不会改动整句时间", style = COUITheme.textStyles.bodyXS, color = COUITheme.colorScheme.labelSecondary)
                    }
                }
            } else {
                Text(
                    "＋ / − 微调这句 0.1 秒 · ＋ 记整句时间 · ▶ 从这句开始播 · 右上「应用」带回编辑页；开启「逐字」可做滚动歌词",
                    style = COUITheme.textStyles.bodyXS,
                    color = COUITheme.colorScheme.labelSecondaryVariant,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }

            if (lines.isEmpty()) {
                Text(
                    "还没有歌词。\n先在上一页的歌词框里每行写一句，再点进来打轴。",
                    style = COUITheme.textStyles.bodyM,
                    color = COUITheme.colorScheme.labelSecondary,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 60.dp)
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxWidth().weight(1f)
                ) {
                    itemsIndexed(lines) { i, line ->
                        val isCurrent = i == currentRow
                        val rowVersion = version
                        LineRow(
                            line = line,
                            isCurrent = isCurrent,
                            rowVersion = rowVersion,
                            wordMode = wordMode,
                            onEdit = { openEdit(i) },
                            onNudgeUp = { nudgeUp(i) },
                            onNudgeDown = { nudgeDown(i) },
                            onStamp = { if (wordMode) stampNextChar(i) else stamp(i) },
                            onStampChar = { wi -> stampChar(i, wi) },
                            onClearWords = { clearWords(i) },
                            onPlay = { playRow(i) }
                        )
                    }
                }
            }

            // 底部播放区
            Box(Modifier.fillMaxWidth().background(COUITheme.colorScheme.surface)) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                        Text(
                            headerText,
                            style = COUITheme.textStyles.bodyM,
                            color = COUITheme.colorScheme.labelPrimary
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(timeCur, style = COUITheme.textStyles.bodyXS, color = COUITheme.colorScheme.labelSecondary)
                        Slider(
                            value = seekF,
                            onValueChange = { v ->
                                dragging = true
                                seekF = v
                                val p = player
                                if (p != null && prepared) {
                                    val dur = p.duration
                                    if (dur > 0) {
                                        p.seekTo((dur * v / 1000f).toInt())
                                        timeCur = LrcUtil.shortTime((dur * v / 1000f).toLong())
                                    }
                                }
                            },
                            onValueChangeFinished = { dragging = false },
                            valueRange = 0f..1000f,
                            modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                        )
                        Text(timeTotal, style = COUITheme.textStyles.bodyXS, color = COUITheme.colorScheme.labelSecondary)
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FieldPill("5 <<", Modifier.width(74.dp).height(42.dp)) { seekBy(-5000) }
                        Button(
                            onClick = { togglePlay() },
                            colors = ButtonDefaults.buttonColorsPrimary(),
                            modifier = Modifier.weight(1f).height(42.dp).padding(horizontal = 10.dp)
                        ) {
                            Icon(
                                imageVector = if (playing) COUIIcons.Pause else COUIIcons.Play,
                                contentDescription = if (playing) "暂停" else "播放"
                            )
                        }
                        FieldPill(">> 5", Modifier.width(74.dp).height(42.dp)) { seekBy(5000) }
                    }
                }
            }
        }

        if (editIndex >= 0 && editIndex < lines.size) {
            Dialog(onDismissRequest = { editIndex = -1 }) {
                Card {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("第 ${editIndex + 1} 句", style = COUITheme.textStyles.bodyL)
                        TextField(
                            value = editText,
                            onValueChange = { editText = it },
                            label = "歌词",
                            backgroundMode = TextFieldMode.Rectangle,
                            minLines = 2,
                            maxLines = 6,
                            modifier = Modifier.fillMaxWidth()
                        )
                        DialogButtonBar(
                            negative = DialogButtonBarAction(text = "取消", onClick = { editIndex = -1 }),
                            positive = DialogButtonBarAction(
                                text = "保存",
                                recommended = true,
                                onClick = {
                                    val line = lines[editIndex]
                                    val now = editText.trim()
                                    if (now != line.text) {
                                        if (line.hasWords()) {
                                            line.words.clear()
                                            if (!warnedWords) {
                                                warnedWords = true
                                                toast("改了这一句的文字，它的逐字时间就清掉了")
                                            }
                                        }
                                        line.text = now
                                        version++
                                        refreshHeader()
                                    }
                                    editIndex = -1
                                }
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LineRow(
    line: LrcUtil.Line,
    isCurrent: Boolean,
    rowVersion: Int,
    wordMode: Boolean,
    onEdit: () -> Unit,
    onNudgeUp: () -> Unit,
    onNudgeDown: () -> Unit,
    onStamp: () -> Unit,
    onStampChar: (Int) -> Unit,
    onClearWords: () -> Unit,
    onPlay: () -> Unit
) {
    val rowShape = RoundedCornerShape(14.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(rowShape)
            .background(
                if (isCurrent) COUITheme.colorScheme.primary.copy(alpha = 0.10f)
                else COUITheme.colorScheme.backgroundWithCard
            )
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 左侧：+ / 时间 / −（逐字模式下禁用，不允许调整整句时间）
        Column(
            Modifier.width(62.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            FieldPill("+", Modifier.width(34.dp).height(32.dp), repeat = true, enabled = !wordMode, onAction = onNudgeUp)
            Text(
                if (line.hasTime()) LrcUtil.formatTime(line.time) else "--:--.--",
                style = COUITheme.textStyles.bodyXS,
                color = COUITheme.colorScheme.labelSecondary,
                modifier = Modifier.padding(vertical = 3.dp)
            )
            FieldPill("−", Modifier.width(34.dp).height(32.dp), repeat = true, enabled = !wordMode, onAction = onNudgeDown)
        }

        if (wordMode) {
            // 逐字模式：按字切成可点的小色块，播放到对应字时点一下记时。
            val chipsText: List<String> = if (line.hasWords()) {
                line.words.map { it.text }
            } else {
                line.text.map { it.toString() }
            }
            // 模型 Word.time 是普通可变字段、不可被 Compose 观察，这里在句内维护一份
            // Compose 状态快照：点击立即回写，行版本变化（载入/清空/改字）时再从模型同步。
            val wordTimes = remember(line) {
                mutableStateListOf<Long>().apply { addAll(line.words.map { it.time }) }
            }
            LaunchedEffect(rowVersion) {
                wordTimes.clear()
                wordTimes.addAll(line.words.map { it.time })
            }
            val pending = wordTimes.indexOfFirst { it < 0 }
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                chipsText.chunked(6).forEachIndexed { ri, row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEachIndexed { ci, t ->
                            val idx = ri * 6 + ci
                            val stamped = idx < wordTimes.size && wordTimes[idx] >= 0
                            val isPending = idx == pending
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        if (stamped) COUITheme.colorScheme.primary.copy(alpha = 0.16f)
                                        else COUITheme.colorScheme.backgroundWithCard
                                    )
                                    .then(
                                        if (isPending) Modifier.border(
                                            1.dp,
                                            COUITheme.colorScheme.primary,
                                            RoundedCornerShape(8.dp)
                                        ) else Modifier
                                    )
                                    .clickable {
                                        onStampChar(idx)
                                        // 立即把模型里的新时间回写本地快照，蓝色/描边即时跟随
                                        val w = line.words.getOrNull(idx)
                                        if (w != null) {
                                            if (idx < wordTimes.size) wordTimes[idx] = w.time
                                            else wordTimes.add(w.time)
                                        }
                                    }
                                    .padding(horizontal = 6.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    t,
                                    style = COUITheme.textStyles.bodyM,
                                    color = if (stamped) COUITheme.colorScheme.primary
                                    else COUITheme.colorScheme.labelPrimary
                                )
                            }
                        }
                    }
                }
                if (line.hasWords()) {
                    val done = pending < 0
                    Text(
                        if (done) "本句逐字已记完；再按 ＋ 跳到下一句" else "清空这句的逐字时间",
                        style = COUITheme.textStyles.caption,
                        color = COUITheme.colorScheme.labelSecondary,
                        modifier = if (done) Modifier else Modifier.clickable { onClearWords() }
                    )
                }
            }
        } else {
            // 中间歌词文字（点击改字，居中显示）
            Row(
                Modifier
                    .weight(1f)
                    .padding(horizontal = 10.dp)
                    .clickable { onEdit() },
                horizontalArrangement = Arrangement.Center
            ) {
                Text(
                    line.text,
                    style = COUITheme.textStyles.bodyM,
                    color = COUITheme.colorScheme.labelPrimary,
                    maxLines = 3
                )
            }
        }

        // 右侧：记时 ＋ / 播放 ▶
        FieldPill("＋", Modifier.width(34.dp).height(34.dp), tint = true, onAction = onStamp)
        Spacer(Modifier.width(6.dp))
        FieldPill("▶", Modifier.width(34.dp).height(34.dp), onAction = onPlay)
    }
}

/** 开关型小胶囊：开态高亮蓝底蓝字，点一下切换。 */
@Composable
private fun TogglePill(text: String, active: Boolean, onAction: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (active) COUITheme.colorScheme.primary.copy(alpha = 0.16f)
                else COUITheme.colorScheme.backgroundWithCard
            )
            .clickable(onClick = onAction)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        Alignment.Center
    ) {
        Text(
            text,
            style = COUITheme.textStyles.bodyS,
            color = if (active) COUITheme.colorScheme.primary else COUITheme.colorScheme.labelPrimary
        )
    }
}

/** 旧版那种小字段按钮：浅底圆角，居中文字。 */
@Composable
private fun FieldPill(
    text: String,
    modifier: Modifier = Modifier,
    tint: Boolean = false,
    repeat: Boolean = false,
    enabled: Boolean = true,
    onAction: () -> Unit
) {
    val base = modifier
        .clip(RoundedCornerShape(12.dp))
        .background(COUITheme.colorScheme.backgroundWithCard)
    val withAction = when {
        !enabled -> base
        repeat -> base.nudgeRepeat(onAction)
        else -> base.clickable(onClick = onAction)
    }
    Box(withAction, Alignment.Center) {
        Text(
            text,
            style = COUITheme.textStyles.bodyS,
            color = when {
                !enabled -> COUITheme.colorScheme.labelSecondary
                tint -> COUITheme.colorScheme.primary
                else -> COUITheme.colorScheme.labelPrimary
            }
        )
    }
}

/** 点一下触发一次；按住约 0.3 秒后开始每 80ms 重复触发，松手停止。 */
@Composable
private fun Modifier.nudgeRepeat(onNudge: () -> Unit): Modifier {
    val current = rememberUpdatedState(onNudge)
    val scope = rememberCoroutineScope()
    return this.pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            var repeated = false
            val job = scope.launch {
                delay(300)
                repeated = true
                while (isActive) {
                    current.value()
                    delay(80)
                }
            }
            var released = false
            do {
                val event = awaitPointerEvent()
                released = event.changes.any { !it.pressed }
            } while (!released)
            job.cancel()
            if (!repeated) current.value()
        }
    }
}
