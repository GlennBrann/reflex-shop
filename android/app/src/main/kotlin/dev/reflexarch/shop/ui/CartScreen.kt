package dev.reflexarch.shop.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.reflexarch.shop.core.screens.CartAction
import dev.reflexarch.shop.core.screens.CartState
import dev.reflexarch.shop.core.screens.CartViewModel

@Composable
fun CartScreen(vm: CartViewModel, modifier: Modifier = Modifier) {
    val state by vm.state.collectAsStateWithLifecycle()
    Box(modifier) {
        ScreenScaffold(title = "Cart") { padding ->
            val content = Modifier.padding(padding).fillMaxSize()
            if (state.lines.isEmpty()) {
                val confirmation = state.orderConfirmation
                if (confirmation != null) {
                    Message(
                        // Announced by TalkBack when the order goes through.
                        content.semantics { liveRegion = LiveRegionMode.Polite },
                        icon = Icons.Outlined.CheckCircle,
                        title = confirmation,
                        body = "Thanks for shopping!",
                    )
                } else {
                    Message(content, icon = Icons.Outlined.ShoppingCart, title = "Your cart is empty", body = "Add something from the Shop tab.")
                }
            } else {
                LazyColumn(content) {
                    items(state.lines, key = { it.productID }) { line ->
                        CartLineRow(line, onRemove = { vm.send(CartAction.Remove(line.productID)) })
                        HorizontalDivider()
                    }
                    item {
                        Row(Modifier.padding(16.dp)) {
                            Text("Total", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Text(state.total, fontWeight = FontWeight.Bold)
                        }
                        Button(
                            onClick = { vm.send(CartAction.Checkout) },
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        ) { Text("Checkout") }
                    }
                }
            }
        }
    }
}

@Composable
private fun CartLineRow(line: CartState.Line, onRemove: () -> Unit) {
    ListItem(
        // One TalkBack stop for the line ("2 ×, Reflex Tee, $50.00") instead of three. The
        // Remove button stays separate and says what it removes.
        modifier = Modifier.semantics(mergeDescendants = true) {},
        leadingContent = { Text("${line.quantity} ×", color = MaterialTheme.colorScheme.onSurfaceVariant) },
        trailingContent = {
            Row {
                Text(line.lineTotal, modifier = Modifier.padding(top = 12.dp, end = 4.dp))
                IconButton(onClick = onRemove) {
                    Icon(Icons.Outlined.Delete, contentDescription = "Remove ${line.title}")
                }
            }
        },
    ) { Text(line.title) }
}
