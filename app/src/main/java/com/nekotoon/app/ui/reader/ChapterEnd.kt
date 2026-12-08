package com.nekotoon.app.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import com.nekotoon.app.ui.common.PrimaryButton
import com.nekotoon.app.ui.common.SecondaryButton
import com.nekotoon.app.ui.theme.Spacing

/** 黑底上的说明文字，同 [ReaderEndPage]。 */
private const val HINT_ALPHA = 0.6f

/**
 * 合集里一话的结尾页（代替 [ReaderEndPage]）：「第 N 话 · 完」+ 上一话 / 目录 / 下一话。
 * 到这里之后继续拉动会进入下一话（见 [ChapterPullBox]）。
 */
@Composable
fun ChapterEndCard(
    nav: SeriesNav,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onToc: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.padding(Spacing.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.lg),
        ) {
            Text(
                text = "第 ${nav.idx} 话 · 完",
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
            )
            if (nav.total > 0) {
                Text(
                    text = "共 ${nav.total} 话",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = HINT_ALPHA),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                SecondaryButton(onClick = onPrev, enabled = nav.prevAid != null) {
                    Text(chapterEndPrevLabel(nav))
                }
                SecondaryButton(onClick = onToc) { Text("目录") }
                PrimaryButton(onClick = onNext, enabled = nav.nextAid != null) {
                    Text(chapterEndNextLabel(nav))
                }
            }
            Text(
                text = chapterEndHint(nav),
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = HINT_ALPHA),
                textAlign = TextAlign.Center,
            )
        }
    }
}
