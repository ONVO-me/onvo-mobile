package me.onvo.shared.posts.list

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import me.onvo.design.components.SkeletonBox
import me.onvo.design.components.SkeletonCircle
import me.onvo.design.components.SkeletonLine
import me.onvo.design.components.skeleton
import me.onvo.design.theme.OnvoSpacing
import me.onvo.shared.posts.card.PostColumns
import me.onvo.shared.posts.card.PostMetrics
import me.onvo.shared.posts.card.bottomLine

/** Rows in the shape of what is coming. */
@Composable
fun PostSkeletons(
    modifier: Modifier = Modifier,
    count: Int = 5,
) {
    Column(modifier.fillMaxWidth().skeleton()) {
        repeat(count) { PostSkeleton(showsMedia = it % 3 == 1) }
    }
}

@Composable
fun PostSkeleton(
    modifier: Modifier = Modifier,
    showsMedia: Boolean = false,
) {
    PostColumns(
        face = { SkeletonCircle(size = PostMetrics.face) },
        modifier = modifier.readable().bottomLine().padding(OnvoSpacing.lg),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
                SkeletonBox(Modifier.size(104.dp, 13.dp))
                SkeletonBox(Modifier.size(64.dp, 13.dp))
            }
            SkeletonLine()
            SkeletonLine(Modifier.fillMaxWidth(0.72f))
            if (showsMedia) SkeletonBox(Modifier.fillMaxWidth().aspectRatio(16f / 9f))
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(48.dp)) {
                repeat(3) { SkeletonBox(Modifier.width(28.dp).height(12.dp)) }
            }
        }
    }
}
