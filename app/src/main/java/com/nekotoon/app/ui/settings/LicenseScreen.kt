package com.nekotoon.app.ui.settings

import androidx.annotation.RawRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.nekotoon.app.R
import com.nekotoon.app.ui.common.AppTopBar
import com.nekotoon.app.ui.common.CountPillButton
import com.nekotoon.app.ui.common.RowSubtitle
import com.nekotoon.app.ui.common.RowTitle
import com.nekotoon.app.ui.common.SettingsCard
import com.nekotoon.app.ui.common.SettingsCardPosition
import com.nekotoon.app.ui.common.SettingsContentCard
import com.nekotoon.app.ui.common.SettingsGroup
import com.nekotoon.app.ui.common.SettingsHeaderCard
import com.nekotoon.app.ui.common.SettingsRowShell
import com.nekotoon.app.ui.theme.Motion
import com.nekotoon.app.ui.theme.Spacing

/**
 * 「开源许可」二级页。
 *
 * 四组：本应用 / 内置字体 / 第三方组件的 Apache-2.0 组 / 第三方组件的 MIT 组。
 * 除「本应用」外每组一张卡，卡内自上而下是：
 *
 * ```
 * 内置字体                  [OFL 1.1 ⌄]   ← 行；右端那枚胶囊是这一组唯一的点击目标
 * NekoToon Serif 由 Noto Serif SC 派生…   ← 说明
 * （展开时）Copyright 2012 Google Inc. …  ← 协议全文
 * ```
 *
 * ⚠️ 标题与说明之间**不画分割线** —— 分割线是本项目固定不用的形态（分组靠 2dp 缝、
 * 行靠内边距分层），整页只有这一处例外的话就成了又一种语言。
 *
 * 协议名从标题里挪进胶囊：标题那一行放不下「第三方组件 · Apache License 2.0」这么长
 * 一串再加一个控件，硬塞必然把协议名截掉。
 *
 * **组件清单常驻可见，协议全文默认收起。** 清单是给人看的（这一页要回答的是
 * 「包里有什么」），17KB 英文正文是给法律看的 —— 直接铺开会把清单淹掉。
 *
 * 三份全文（OFL 1.1 / Apache-2.0 / MIT）从 `res/raw/` 原样读出，**不要改写、
 * 翻译或摘要** —— 协议要求随分发附上的就是那几份原文。
 *
 * ⚠️ 组件清单是静态文字，而 `app/build.gradle.kts` 把 `META-INF/LICENSE*` /
 * `NOTICE*` 排除在 APK 之外，所以这一页是唯一的合规出口。改依赖后对着
 * `./gradlew app:dependencies --configuration releaseRuntimeClasspath` 核一遍。
 *
 * 不用 `MarkdownBody`：这几份都是纯文本，交给 Markdown 会把段内单换行压成空格
 * （见 `Markdown.kt`），`---` 分隔行也会变成画出来的分割线。
 * 也不放 GPL-3.0 全文（约 35KB）：本应用自己的协议走仓库链接就够，
 * 为它再铺一屏正文不划算。
 */
@Composable
fun LicenseSection(onBack: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize()) {
        AppTopBar(onBack = onBack, title = SettingsSection.LICENSE.title)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                // 左右 16dp 内边距由**页面**提供，卡片自身不带
                .padding(horizontal = Spacing.lg)
                .padding(bottom = Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.xxl),
        ) {
            SettingsGroup {
                SettingsHeaderCard(
                    position = SettingsCardPosition.SINGLE,
                    title = "本应用",
                    subtitle = "NekoToon 以 GNU General Public License v3.0 授权。" +
                        "完整源码与协议全文见「关于」里的 GitHub 仓库。",
                )
            }

            SettingsGroup {
                LicenseGroup(
                    title = "内置字体",
                    licenseName = "OFL 1.1",
                    subtitle = "NekoToon Serif 由 Noto Serif SC 派生，属于 OFL 意义上的修改版：" +
                        "做了子集化与改名，并对齐了垂直度量与拉丁字宽。",
                    text = rawText(R.raw.ofl),
                )
            }

            SettingsGroup {
                LicenseGroup(
                    title = "第三方组件",
                    licenseName = "Apache-2.0",
                    subtitle = "版权归各自作者所有。",
                    text = rawText(R.raw.apache2),
                ) {
                    ComponentList()
                }
            }

            SettingsGroup {
                LicenseGroup(
                    title = "第三方组件",
                    licenseName = "MIT",
                    subtitle = "MaterialKolor — Copyright (c) 2025 Jordon de Hoog。\n" +
                        "Colormath — Copyright 2021 AJ Alt。",
                    text = rawText(R.raw.mit),
                )
            }
        }
    }
}

/**
 * 一组「标题卡 +（可选的）附带内容卡」。
 *
 * 点标题行右端那枚胶囊开合协议全文。**整行不可点** —— 触达区只留在胶囊上
 * （[CountPillButton] 自己带 48dp 的槽位），免得点标题也展开、把「标题」读成一个开关。
 *
 * 卡片 `position` 只看有没有附带内容卡，**不随展开状态变**：标题卡无论如何都在，
 * 所以展开时不会出现圆角在 28dp / 4dp 之间跳一下。
 */
@Composable
private fun LicenseGroup(
    title: String,
    licenseName: String,
    subtitle: String,
    text: String,
    content: (@Composable () -> Unit)? = null,
) {
    var expanded by remember { mutableStateOf(false) }

    SettingsCard(
        position = if (content == null) SettingsCardPosition.SINGLE else SettingsCardPosition.FIRST,
    ) {
        SettingsRowShell(onClick = null, enabled = true) {
            Column(modifier = Modifier.weight(1f)) {
                RowTitle(title = title, enabled = true)
            }
            CountPillButton(
                text = licenseName,
                icon = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                onClick = { expanded = !expanded },
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.lg)
                .padding(bottom = Spacing.md),
        ) {
            RowSubtitle(text = subtitle, enabled = true)

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(
                    animationSpec = Motion.settleSize,
                    expandFrom = Alignment.Top,
                ) + fadeIn(animationSpec = Motion.fade()),
                exit = shrinkVertically(
                    animationSpec = Motion.settleSize,
                    shrinkTowards = Alignment.Top,
                ) + fadeOut(animationSpec = Motion.fade()),
            ) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = Spacing.md),
                )
            }
        }
    }

    if (content != null) {
        val tail = content
        SettingsContentCard(
            position = SettingsCardPosition.LAST,
            verticalPadding = Spacing.md,
        ) {
            tail()
        }
    }
}

/** Apache-2.0 那一组按上游项目分组。⚠️ **不写版本号** —— 版本号腐烂得比组件名快。 */
private val APACHE_COMPONENTS: List<Pair<String, String>> = listOf(
    "AndroidX / Jetpack Compose（Google）" to
        "activity、annotation、appcompat、arch.core、autofill、biometric、collection、" +
        "compose.animation、compose.foundation、compose.material、compose.material3、" +
        "compose.runtime、compose.ui、concurrent、core、cursoradapter、customview、datastore、" +
        "drawerlayout、emoji2、exifinterface、fragment、graphics、interpolator、lifecycle、" +
        "loader、navigation、navigationevent、profileinstaller、resourceinspection、room、" +
        "savedstate、sqlite、startup、tracing、vectordrawable、versionedparcelable、viewpager、" +
        "window、work",
    "Google（AndroidX 之外的库）" to
        "Accompanist Drawable Painter、Guava ListenableFuture、" +
        "Material Color Utilities（material-foundation，经 MaterialKolor 改写为 Kotlin）",
    "JetBrains" to
        "Kotlin 标准库、kotlinx.coroutines、kotlinx.serialization、Markdown、Annotations、" +
        "Compose Multiplatform 运行时",
    "Square" to "OkHttp、Okio、Retrofit",
    "Coil 3（Coil Contributors）" to "coil、coil-compose、coil-gif、coil-network-okhttp",
    "Kyant" to
        "Shapes。另有 Backdrop 的本地修改版（改了源层局部记录与离屏录制缓存两处）。",
    "JSpecify、Poko 注解" to "jspecify、poko-annotations（Drew Hamilton）",
)

@Composable
private fun ComponentList() {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        APACHE_COMPONENTS.forEach { (owner, modules) ->
            Column {
                Text(
                    text = owner,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = modules,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = Spacing.xs),
                )
            }
        }
    }
}

@Composable
private fun rawText(@RawRes id: Int): String {
    val context = LocalContext.current
    return remember(id) {
        context.resources.openRawResource(id).bufferedReader().use { it.readText() }
    }
}
