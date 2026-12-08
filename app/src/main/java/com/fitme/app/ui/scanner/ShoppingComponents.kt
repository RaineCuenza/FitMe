package com.fitme.app.ui.scanner

import androidx.core.net.toUri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.ImageNotSupported
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import com.fitme.app.domain.scanner.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import java.net.URI

object ShopeeSearch {
    fun keywords(item: com.fitme.app.data.local.ClothingItemEntity): String = ShoppingSearch.catalogKeywords(item)
    fun uri(keywords: String): android.net.Uri = ShoppingSearch.shopeeUrl(keywords).toUri()
}

@Composable
internal fun ShopeeButton(keywords: String) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val url = androidx.compose.runtime.remember(keywords) { ShopeeSearch.uri(keywords).toString() }
    var error by androidx.compose.runtime.remember(url) { androidx.compose.runtime.mutableStateOf<String?>(null) }
    var copyMenu by androidx.compose.runtime.remember(url) { androidx.compose.runtime.mutableStateOf(false) }
    fun open() { error = null; openShoppingLink(context, url) { error = it } }
    fun copy(value: String, label: String) {
        context.getSystemService(android.content.ClipboardManager::class.java)
            ?.setPrimaryClip(android.content.ClipData.newPlainText(label, value))
        android.widget.Toast.makeText(context, "$label copied", android.widget.Toast.LENGTH_SHORT).show()
        error = null
    }
    Column {
        Text("Shopee Philippines · Search results", style = MaterialTheme.typography.labelSmall)
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = ::open) { Text("Search on Shopee") }
            Box {
                TextButton(onClick = { copyMenu = true }) { Text("Copy search") }
                DropdownMenu(expanded = copyMenu, onDismissRequest = { copyMenu = false }) {
                    DropdownMenuItem(text = { Text("Copy search link") }, onClick = {
                        copyMenu = false; copy(url, "Search link")
                    })
                    DropdownMenuItem(text = { Text("Copy keywords") }, onClick = {
                        copyMenu = false; copy(keywords, "Search keywords")
                    })
                }
            }
        }
    }
    error?.let { message ->
        AlertDialog(onDismissRequest = { error = null }, title = { Text("Shopping link unavailable") },
            text = { Column { Text(message); TextButton(onClick = { copy(url, "Search link") }) { Text("Copy link") } } },
            confirmButton = { TextButton(onClick = ::open) { Text("Try again") } },
            dismissButton = { TextButton(onClick = { error = null }) { Text("Close") } })
    }
}

@Composable internal fun ProductCard(product: SimilarProduct, saved: Boolean, onShop: () -> Unit, onSave: () -> Unit,
    enabled: Boolean, modifier: Modifier = Modifier) {
    OutlinedCard(modifier) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SubcomposeAsyncImage(model = product.thumbnail, contentDescription = product.title,
                modifier = Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(16.dp)), contentScale = ContentScale.Fit,
                loading = { Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp)) } },
                error = { Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Outlined.ImageNotSupported, null); Text("Image unavailable", style = MaterialTheme.typography.bodySmall)
                } })
            Text(if (product.destinationKind == "VISUAL_MATCH") "Visual match · check listing" else "Similar product", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
            Text(product.title, style = MaterialTheme.typography.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
            product.source?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            Text(product.price?.let { price -> if (product.currency == "PHP" && !price.contains('₱') && !price.contains("PHP", true)) "PHP $price" else price }
                ?: "Price not provided", style = MaterialTheme.typography.titleMedium)
            product.rating?.let { Text("Product rating: $it / 5${product.reviews?.let { count -> " · $count reviews" }.orEmpty()}", style = MaterialTheme.typography.bodySmall) }
            if (product.rating == null) product.reviews?.let { Text("$it reviews", style = MaterialTheme.typography.bodySmall) }
            product.description?.let { Text(it, maxLines = 3, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall) }
            product.inStock?.let { Text(if (it) "Listed as in stock" else "Listed as out of stock", style = MaterialTheme.typography.bodySmall) }
            Text(runCatching { URI(product.url).host }.getOrDefault(""), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = onShop, modifier = Modifier.weight(1f)) { Text(if (product.destinationKind == "VISUAL_MATCH") "View match" else "Shop Now") }
                IconButton(onClick = onSave, enabled = enabled) {
                    Icon(if (saved) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                        if (saved) "Remove ${product.title} from favorites" else "Save ${product.title} to favorites")
                }
            }
        }
    }
}
