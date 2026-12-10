package com.client.xvideos.l.ui.screens.screenFullScreen.molecule

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerScope
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp

@Composable
internal fun LFullScreenPager(
    state: PagerState,
    vertical: Boolean,
    key: (Int) -> Any,
    pageContent: @Composable PagerScope.(Int) -> Unit,
) {
    if (vertical) {
        VerticalPager(
            state = state,
            modifier = Modifier.fillMaxSize(),
            pageSpacing = 0.dp,
            beyondViewportPageCount = 1,
            key = key,
            pageContent = pageContent,
        )
    } else {
        HorizontalPager(
            state = state,
            modifier = Modifier.fillMaxSize(),
            pageSpacing = 0.dp,
            beyondViewportPageCount = 1,
            reverseLayout = false,
            key = key,
            pageContent = pageContent,
        )
    }
}

@Preview(widthDp = 240, heightDp = 320)
@Composable
private fun LFullScreenPagerPreview() {
    LFullScreenPager(rememberPagerState(pageCount = { 2 }), vertical = false, key = { it }) { page ->
        Text("Страница ${page + 1}")
    }
}
