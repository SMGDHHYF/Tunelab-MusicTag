package com.tunelab.musictag

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.IconButton
import io.github.suqi8.coui.kmp.basic.SmallTopAppBar
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.Back
import io.github.suqi8.coui.kmp.icon.extended.Music
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.theme.ColorSchemeMode
import io.github.suqi8.coui.kmp.theme.ThemeController

/** 二级界面共用的 COUI 排版件。 */

/**
 * 按应用内「外观」偏好构造主题控制器：0 跟随系统 / 1 浅色 / 2 深色。
 * [mode] 变化时重建控制器，COUITheme 原地切换配色，不重建 Activity，避免切换外观时闪一下。
 */
@Composable
fun rememberAppThemeController(mode: Int = Util.themeMode(LocalContext.current)): ThemeController {
    val scheme = when (mode) {
        Util.THEME_LIGHT -> ColorSchemeMode.Light
        Util.THEME_DARK -> ColorSchemeMode.Dark
        else -> ColorSchemeMode.System
    }
    return remember(mode) { ThemeController(scheme) }
}

@Composable
fun CouiPanelScroll(topPadding: Dp = 0.dp, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = topPadding, bottom = 18.dp),
        content = content
    )
}

@Composable
fun CouiHeader(title: String, desc: String) {
    Text(title, style = COUITheme.textStyles.headlineXS)
    Spacer(Modifier.height(8.dp))
    Text(desc, style = COUITheme.textStyles.bodyM, color = COUITheme.colorScheme.labelSecondary)
}

@Composable
fun CouiSectionTitle(text: String) {
    Text(text, style = COUITheme.textStyles.bodyL)
}

@Composable
fun CouiDivider() {
    Box(
        Modifier
            .fillMaxWidth()
            .height(1.dp)
            .padding(horizontal = 16.dp)
            .background(COUITheme.colorScheme.divider)
    )
}

@Composable
fun CouiTopBar(title: String, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    SmallTopAppBar(
        title = title,
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(COUIIcons.Back, contentDescription = "返回")
            }
        },
        actions = actions
    )
}

@Composable
fun CouiCover(cover: Bitmap?, size: Dp = 200.dp, corner: Dp = 16.dp) {
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(corner))
            .background(COUITheme.colorScheme.backgroundWithCard),
        Alignment.Center
    ) {
        if (cover != null) {
            Image(
                bitmap = cover.asImageBitmap(),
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
