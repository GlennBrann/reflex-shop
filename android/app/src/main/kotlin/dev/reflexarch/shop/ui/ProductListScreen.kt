package dev.reflexarch.shop.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.reflexarch.shop.core.screens.ProductListAction
import dev.reflexarch.shop.core.screens.ProductListState
import dev.reflexarch.shop.core.screens.ProductListViewModel

@Composable
fun ProductListScreen(vm: ProductListViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    ScreenScaffold(title = "Reflex Shop") { padding ->
        val modifier = Modifier.padding(padding).fillMaxSize()
        when {
            state.isLoading -> Message(modifier, title = "Loading products…") { CircularProgressIndicator() }
            state.errorMessage != null -> Message(
                modifier,
                icon = Icons.Outlined.Warning,
                title = "Something went wrong",
                body = state.errorMessage,
            ) { Button(onClick = { vm.send(ProductListAction.Retry) }) { Text("Retry") } }
            // Even "empty" comes from state: the View doesn't decide it.
            state.emptyMessage != null -> Message(modifier, icon = Icons.Outlined.Info, title = "Nothing here", body = state.emptyMessage)
            else -> LazyColumn(modifier) {
                items(state.rows, key = { it.id }) { row ->
                    ProductRow(row, onClick = { vm.send(ProductListAction.SelectProduct(row.id)) })
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun ProductRow(row: ProductListState.Row, onClick: () -> Unit) {
    ListItem(
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(row.price, style = MaterialTheme.typography.bodyLarge)
                // Decoration only: a null description keeps TalkBack from reading it.
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
            }
        },
        // TalkBack reads "Double-tap to show product details".
        modifier = Modifier.clickable(onClickLabel = "Show product details", onClick = onClick),
    ) { Text(row.title) }
}

/** A centred status message: loading, error or empty. */
@Composable
internal fun Message(
    modifier: Modifier,
    title: String,
    icon: ImageVector? = null,
    body: String? = null,
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier = modifier.padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        if (body != null) {
            Text(body, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
        action?.invoke()
    }
}
