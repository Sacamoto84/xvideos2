package com.client.xvideos.l.ui.screens.explorer.tab.saved.subscribedAlbums.molecule

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.client.xvideos.common.ui.atom.ListLoadError
import com.client.xvideos.l.repository.withoutLNetworkDetails

@Composable
fun SubscribedAlbumsEmptyOrErrorState(
    topInset: Dp,
    errorMessage: String?,
    onRetry: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (errorMessage != null) {
        ListLoadError(
            message = "Не удалось загрузить подписки",
            onRetry = onRetry,
            modifier = modifier.fillMaxSize().padding(top = topInset),
            details = errorMessage.withoutLNetworkDetails(),
        )
    } else {
        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(top = topInset, start = 24.dp, end = 24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Outlined.Subscriptions,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier
                    .width(64.dp)
                    .height(64.dp)
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "Нет подписанных альбомов",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Здесь отображаются альбомы, на которые вы подписаны в Luscious",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(16.dp))
            OutlinedButton(onClick = onRefresh) {
                Text("Обновить")
            }
        }
    }
}

@Preview
@Composable
private fun SubscribedAlbumsEmptyOrErrorStateEmptyPreview() {
    SubscribedAlbumsEmptyOrErrorState(
        topInset = 24.dp,
        errorMessage = null,
        onRetry = {},
        onRefresh = {}
    )
}

@Preview
@Composable
private fun SubscribedAlbumsEmptyOrErrorStateErrorPreview() {
    SubscribedAlbumsEmptyOrErrorState(
        topInset = 24.dp,
        errorMessage = "Ошибка соединения",
        onRetry = {},
        onRefresh = {}
    )
}
