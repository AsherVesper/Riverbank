package com.riverbank.money.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import com.riverbank.money.ui.theme.BlockGap
import com.riverbank.money.ui.theme.ScreenMargin

/**
 * Page skeleton: the header is chrome and never moves, only the list scrolls. A hairline at their
 * boundary fades in once content has travelled under it, which is what tells you there is more above
 * without a shadow, a card, or a sticky header that jumps.
 */
@Composable
fun ScreenChrome(
    modifier: Modifier = Modifier,
    header: @Composable ColumnScope.() -> Unit,
    content: LazyListScope.() -> Unit,
) {
    val listState = rememberLazyListState()
    val scrolled = listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0
    val hairline by animateFloatAsState(if (scrolled) 1f else 0f, tween(160), label = "liftOnScroll")

    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ScreenMargin)
                .padding(top = 28.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(BlockGap),
            content = header,
        )
        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = ScreenMargin)
                .height(1.dp)
                .graphicsLayer { alpha = hairline }
                .background(MaterialTheme.colorScheme.outlineVariant)
        )
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(start = ScreenMargin, end = ScreenMargin, top = 16.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(BlockGap),
            content = { content() },
        )
    }
}

/** The spring behind every press: stops rather than bounces, so 1.5% reads as solidity. */
private val PressSpring = spring<Float>(dampingRatio = 0.72f, stiffness = 1_600f)

/**
 * Press feedback for whole rows and cards. Scale, not a shadow or a colour wash, because the page
 * has no elevation language to be consistent with.
 */
@Composable
fun Modifier.tappable(enabled: Boolean = true, onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.985f else 1f, PressSpring, label = "pressScale")
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }.clickable(interactionSource = source, indication = LocalIndication.current, enabled = enabled, onClick = onClick)
}
