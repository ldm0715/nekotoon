package com.nekotoon.app.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import com.nekotoon.app.ui.theme.Sizes

/**
 * 用户头像。**所有头像的唯一入口**（目前只有投稿者页）。
 *
 * 不用 [AlbumCover]：那个是作品封面，带 3:4 比例与四角角标，头像只要一个圆。
 *
 * 图片仍走 [workSafeImageModel] —— 头像也可能本身就是一张作品图，
 * 隐蔽 / 不出图两档不能在这里开一个口子。底下的「人」图标兼作占位与失败态。
 */
@Composable
fun UserAvatar(url: String?, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.outlineVariant),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Outlined.Person,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(Sizes.IconEmpty),
        )
        if (!url.isNullOrBlank()) {
            AsyncImage(
                model = workSafeImageModel(url),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
