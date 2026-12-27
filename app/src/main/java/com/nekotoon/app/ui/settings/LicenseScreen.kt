package com.nekotoon.app.ui.settings

import androidx.activity.compose.BackHandler
import androidx.annotation.RawRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.style.TextAlign
import com.nekotoon.app.R
import com.nekotoon.app.ui.common.SettingsTopBar
import com.nekotoon.app.ui.common.SettingsCard
import com.nekotoon.app.ui.common.SettingsCardPosition
import com.nekotoon.app.ui.common.SettingsContentCard
import com.nekotoon.app.ui.common.SettingsGroup
import com.nekotoon.app.ui.common.SettingsHeaderCard
import com.nekotoon.app.ui.common.SettingsRow
import com.nekotoon.app.ui.common.settingsCardPosition
import com.nekotoon.app.ui.theme.Spacing

/**
 * 展示应用、内置字体和开源组件的许可信息。
 *
 * 依赖清单对照 `./gradlew app:dependencies --configuration releaseRuntimeClasspath` 核对；
 * 协议全文从 `res/raw/` 原样读取，不改写或翻译。
 */
@Composable
fun LicenseSection(onBack: () -> Unit) {
    val version = rememberAppVersion()
    val listState = rememberLazyListState()
    var selected by remember { mutableStateOf<PackageLicenseEntry?>(null) }

    BackHandler(enabled = selected != null) {
        selected = null
    }

    val current = selected
    if (current == null) {
        LicenseListView(
            version = version,
            listState = listState,
            onSelect = { selected = it },
            onBack = onBack,
        )
    } else {
        LicenseDetailView(
            entry = current,
            onBack = { selected = null },
        )
    }
}

@Composable
private fun LicenseListView(
    version: String,
    listState: LazyListState,
    onSelect: (PackageLicenseEntry) -> Unit,
    onBack: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        SettingsTopBar(onBack = onBack, title = SettingsSection.LICENSE.title)

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(
                start = Spacing.lg,
                top = Spacing.sm,
                end = Spacing.lg,
                bottom = Spacing.xl,
            ),
        ) {
            item(key = "header") {
                LicenseAppHeader(version = version)
                Spacer(Modifier.height(Spacing.xl))
            }

            itemsIndexed(
                items = LICENSE_ENTRIES,
                key = { _, entry -> entry.name },
            ) { index, entry ->
                SettingsCard(
                    position = settingsCardPosition(index, LICENSE_ENTRIES.size),
                ) {
                    SettingsRow(
                        title = entry.name,
                        subtitle = "${entry.licenses.size} 份许可",
                        onClick = { onSelect(entry) },
                    )
                }
            }
        }
    }
}

@Composable
private fun LicenseAppHeader(version: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = Spacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        Text(
            text = "NekoToon",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        if (version.isNotBlank()) {
            Text(
                text = version,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(Spacing.sm))
        Text(
            text = "GNU General Public License v3.0",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Text(
            text = "Powered by Kotlin & Jetpack Compose",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun LicenseDetailView(
    entry: PackageLicenseEntry,
    onBack: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        SettingsTopBar(onBack = onBack, title = entry.name)

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.lg)
                .padding(bottom = Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.xxl),
        ) {
            entry.licenses.forEach { license ->
                val text = rawText(license.kind.rawRes)
                val subtitle = buildString {
                    license.notice?.takeIf { it.isNotBlank() }?.let { append(it) }
                    if (license.artifacts.isNotEmpty()) {
                        if (isNotEmpty()) append("\n")
                        append(license.artifacts.joinToString("、"))
                    }
                }.ifBlank { null }

                SettingsGroup {
                    SettingsHeaderCard(
                        position = SettingsCardPosition.FIRST,
                        title = license.kind.label,
                        subtitle = subtitle,
                    )
                    SettingsContentCard(
                        position = SettingsCardPosition.LAST,
                        verticalPadding = Spacing.lg,
                    ) {
                        SelectionContainer {
                            Text(
                                text = text,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

private enum class LicenseKind(
    val label: String,
    @param:RawRes val rawRes: Int,
) {
    APACHE_2("Apache License 2.0", R.raw.apache2),
    MIT("MIT License", R.raw.mit),
    OFL_1_1("SIL Open Font License 1.1", R.raw.ofl),
}

private data class LicenseItem(
    val kind: LicenseKind,
    val notice: String? = null,
    val artifacts: List<String> = emptyList(),
)

private data class PackageLicenseEntry(
    val name: String,
    val licenses: List<LicenseItem>,
)

/**
 * 全部运行时开源组件与内置字体清单（按名称字母序排列）。
 */
private val LICENSE_ENTRIES: List<PackageLicenseEntry> = listOf(
    PackageLicenseEntry(
        name = "Accompanist",
        licenses = listOf(
            LicenseItem(
                kind = LicenseKind.APACHE_2,
                notice = "Copyright Google LLC",
                artifacts = listOf("com.google.accompanist:accompanist-drawablepainter"),
            ),
        ),
    ),
    PackageLicenseEntry(
        name = "AndroidX",
        licenses = listOf(
            LicenseItem(
                kind = LicenseKind.APACHE_2,
                notice = "Copyright The Android Open Source Project",
                artifacts = listOf(
                    "activity", "annotation", "appcompat", "arch.core", "autofill",
                    "biometric", "collection", "concurrent", "core", "cursoradapter",
                    "customview", "datastore", "drawerlayout", "emoji2", "exifinterface",
                    "fragment", "graphics", "interpolator", "lifecycle", "loader",
                    "navigation", "navigationevent", "profileinstaller",
                    "resourceinspection", "room", "savedstate", "sqlite", "startup",
                    "tracing", "vectordrawable", "versionedparcelable", "viewpager",
                    "window", "work",
                ),
            ),
        ),
    ),
    PackageLicenseEntry(
        name = "Backdrop",
        licenses = listOf(
            LicenseItem(
                kind = LicenseKind.APACHE_2,
                notice = "Copyright 2025 Kyant（本地修改版，fork 自 Kyant0/backdrop，改了源层局部记录与离屏录制缓存）",
                artifacts = listOf(":libs:backdrop"),
            ),
        ),
    ),
    PackageLicenseEntry(
        name = "Coil 3",
        licenses = listOf(
            LicenseItem(
                kind = LicenseKind.APACHE_2,
                notice = "Copyright Coil Contributors",
                artifacts = listOf(
                    "io.coil-kt.coil3:coil",
                    "coil-compose",
                    "coil-compose-core",
                    "coil-core",
                    "coil-gif",
                    "coil-network-core",
                    "coil-network-okhttp",
                ),
            ),
        ),
    ),
    PackageLicenseEntry(
        name = "Colormath",
        licenses = listOf(
            LicenseItem(
                kind = LicenseKind.MIT,
                notice = "Copyright 2021 AJ Alt",
                artifacts = listOf("com.github.ajalt.colormath:colormath"),
            ),
        ),
    ),
    PackageLicenseEntry(
        name = "Compose Multiplatform",
        licenses = listOf(
            LicenseItem(
                kind = LicenseKind.APACHE_2,
                notice = "Copyright JetBrains s.r.o.",
                artifacts = listOf(
                    "org.jetbrains.compose.animation",
                    "org.jetbrains.compose.foundation",
                    "org.jetbrains.compose.material",
                    "org.jetbrains.compose.material3",
                    "org.jetbrains.compose.runtime",
                    "org.jetbrains.compose.ui",
                    "org.jetbrains.androidx.lifecycle",
                    "org.jetbrains.androidx.savedstate",
                ),
            ),
        ),
    ),
    PackageLicenseEntry(
        name = "Guava",
        licenses = listOf(
            LicenseItem(
                kind = LicenseKind.APACHE_2,
                notice = "Copyright The Guava Authors",
                artifacts = listOf("com.google.guava:listenablefuture"),
            ),
        ),
    ),
    PackageLicenseEntry(
        name = "JetBrains Annotations",
        licenses = listOf(
            LicenseItem(
                kind = LicenseKind.APACHE_2,
                notice = "Copyright JetBrains s.r.o.",
                artifacts = listOf("org.jetbrains:annotations"),
            ),
        ),
    ),
    PackageLicenseEntry(
        name = "JetBrains Markdown",
        licenses = listOf(
            LicenseItem(
                kind = LicenseKind.APACHE_2,
                notice = "Copyright JetBrains s.r.o.",
                artifacts = listOf("org.jetbrains:markdown-jvm"),
            ),
        ),
    ),
    PackageLicenseEntry(
        name = "Jetpack Compose",
        licenses = listOf(
            LicenseItem(
                kind = LicenseKind.APACHE_2,
                notice = "Copyright The Android Open Source Project",
                artifacts = listOf(
                    "androidx.compose.animation",
                    "androidx.compose.foundation",
                    "androidx.compose.material",
                    "androidx.compose.material3",
                    "androidx.compose.runtime",
                    "androidx.compose.ui",
                ),
            ),
        ),
    ),
    PackageLicenseEntry(
        name = "JSpecify",
        licenses = listOf(
            LicenseItem(
                kind = LicenseKind.APACHE_2,
                notice = "Copyright The JSpecify Authors",
                artifacts = listOf("org.jspecify:jspecify"),
            ),
        ),
    ),
    PackageLicenseEntry(
        name = "Kotlin",
        licenses = listOf(
            LicenseItem(
                kind = LicenseKind.APACHE_2,
                notice = "Copyright JetBrains s.r.o.",
                artifacts = listOf(
                    "org.jetbrains.kotlin:kotlin-stdlib",
                    "kotlin-parcelize-runtime",
                    "kotlin-android-extensions-runtime",
                ),
            ),
        ),
    ),
    PackageLicenseEntry(
        name = "kotlinx.coroutines",
        licenses = listOf(
            LicenseItem(
                kind = LicenseKind.APACHE_2,
                notice = "Copyright JetBrains s.r.o.",
                artifacts = listOf(
                    "org.jetbrains.kotlinx:kotlinx-coroutines-core",
                    "kotlinx-coroutines-android",
                ),
            ),
        ),
    ),
    PackageLicenseEntry(
        name = "kotlinx.serialization",
        licenses = listOf(
            LicenseItem(
                kind = LicenseKind.APACHE_2,
                notice = "Copyright JetBrains s.r.o.",
                artifacts = listOf(
                    "org.jetbrains.kotlinx:kotlinx-serialization-core",
                    "kotlinx-serialization-json",
                ),
            ),
        ),
    ),
    PackageLicenseEntry(
        name = "MaterialKolor",
        licenses = listOf(
            LicenseItem(
                kind = LicenseKind.MIT,
                notice = "Copyright (c) 2025 Jordon de Hoog",
                artifacts = listOf("com.materialkolor:material-kolor"),
            ),
            LicenseItem(
                kind = LicenseKind.APACHE_2,
                notice = "Material Color Utilities（material-foundation，由 MaterialKolor 移植为 Kotlin）",
                artifacts = listOf("com.materialkolor:material-color-utilities"),
            ),
        ),
    ),
    PackageLicenseEntry(
        name = "NekoToon Serif (Noto Serif SC)",
        licenses = listOf(
            LicenseItem(
                kind = LicenseKind.OFL_1_1,
                notice = "由 Noto Serif SC 派生，经过子集化、改名及垂直度量和拉丁字宽调整。\n" +
                    "(c) 2017-2024 Adobe (http://www.adobe.com/).",
            ),
        ),
    ),
    PackageLicenseEntry(
        name = "OkHttp",
        licenses = listOf(
            LicenseItem(
                kind = LicenseKind.APACHE_2,
                notice = "Copyright Square, Inc.",
                artifacts = listOf(
                    "com.squareup.okhttp3:okhttp",
                    "com.squareup.okhttp3:logging-interceptor",
                ),
            ),
        ),
    ),
    PackageLicenseEntry(
        name = "Okio",
        licenses = listOf(
            LicenseItem(
                kind = LicenseKind.APACHE_2,
                notice = "Copyright Square, Inc.",
                artifacts = listOf("com.squareup.okio:okio"),
            ),
        ),
    ),
    PackageLicenseEntry(
        name = "Poko",
        licenses = listOf(
            LicenseItem(
                kind = LicenseKind.APACHE_2,
                notice = "Copyright Drew Hamilton",
                artifacts = listOf("dev.drewhamilton.poko:poko-annotations"),
            ),
        ),
    ),
    PackageLicenseEntry(
        name = "Retrofit",
        licenses = listOf(
            LicenseItem(
                kind = LicenseKind.APACHE_2,
                notice = "Copyright Square, Inc.",
                artifacts = listOf(
                    "com.squareup.retrofit2:retrofit",
                    "com.squareup.retrofit2:converter-kotlinx-serialization",
                ),
            ),
        ),
    ),
    PackageLicenseEntry(
        name = "Shapes",
        licenses = listOf(
            LicenseItem(
                kind = LicenseKind.APACHE_2,
                notice = "Copyright Kyant",
                artifacts = listOf("io.github.kyant0:shapes"),
            ),
        ),
    ),
)

@Composable
private fun rawText(@RawRes id: Int): String {
    val context = LocalContext.current
    return remember(id) {
        context.resources.openRawResource(id).bufferedReader().use { it.readText() }
    }
}
