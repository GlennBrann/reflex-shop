package dev.reflexarch.shop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.reflexarch.shop.core.screens.ProductDetailAction
import dev.reflexarch.shop.core.screens.ProductDetailViewModel

@Composable
fun ProductDetailScreen(vm: ProductDetailViewModel, onBack: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    ScreenScaffold(title = state.title, onBack = onBack) { padding ->
        Column(
            modifier = Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Card(Modifier.fillMaxWidth()) {
                Text(state.summary, modifier = Modifier.padding(16.dp))
                HorizontalDivider()
                Row(Modifier.padding(16.dp)) {
                    Text("Price", modifier = Modifier.weight(1f))
                    Text(state.price, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            Card(Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Quantity", modifier = Modifier.weight(1f))
                    // Enabled or not comes from state (canDecrement/canIncrement), never
                    // from a rule written here.
                    FilledTonalIconButton(
                        onClick = { vm.send(ProductDetailAction.Decrement) },
                        enabled = state.canDecrement,
                        modifier = Modifier.semantics { contentDescription = "Decrease quantity" },
                    ) { Text("−", style = MaterialTheme.typography.titleLarge) }
                    Text(
                        "${state.quantity}",
                        modifier = Modifier.widthIn(min = 40.dp),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    FilledTonalIconButton(
                        onClick = { vm.send(ProductDetailAction.Increment) },
                        enabled = state.canIncrement,
                    ) { Icon(Icons.Filled.Add, contentDescription = "Increase quantity") }
                }
                Button(
                    onClick = { vm.send(ProductDetailAction.AddToCart) },
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                ) { Text("Add to cart") }
            }

            state.confirmation?.let { confirmation ->
                Card(Modifier.fillMaxWidth()) {
                    Row(
                        // A polite live region: TalkBack reads the confirmation when it appears.
                        modifier = Modifier.padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.padding(start = 8.dp))
                        Text(confirmation, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}
