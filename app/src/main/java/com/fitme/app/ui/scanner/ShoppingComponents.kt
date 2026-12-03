package com.fitme.app.ui.scanner

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.net.toUri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import com.fitme.app.ui.viewmodel.ItemShoppingState
import java.net.URI
import java.text.DateFormat
import java.util.Date

internal fun openShoppingLink(context: Context, url: String, onError: (String) -> Unit) {
    if (!ShoppingSearch.safeWebUrl(url)) { onError("This shopping link is invalid."); return }
    try { CustomTabsIntent.Builder().build().launchUrl(context, url.toUri()) }
    catch (_: ActivityNotFoundException) {
        try { context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri())) }
        catch (_: ActivityNotFoundException) { onError("Install a browser to open shopping links.") }
    }
}

@Composable
internal fun ShoppingItemSection(
    item: DetectedClothingItem, snapshot: ItemShoppingSnapshot?, status: ItemShoppingState,
    configured: Boolean, busy: Boolean, savedUrls: Set<String>,
    onSearch: () -> Unit, onOpen: (String) -> Unit, onFavorite: (SimilarProduct) -> Unit,
    onSaveSearch: (MarketplaceSearch) -> Unit, onCopy: () -> Unit,
    onVisualSearch: (() -> Unit)? = null
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(item.name, style = MaterialTheme.typography.titleLarge)
        Text("Looking for: ${ShoppingSearch.query(item)}", style = MaterialTheme.typography.bodySmall)
        when {
            status.loading -> {
                Text("Finding similar products…", style = MaterialTheme.typography.bodyMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) { items(2) { ShoppingSkeleton() } }
            }
            status.error != null -> {
                Text(status.error, color = MaterialTheme.colorScheme.error)
                OutlinedButton(onClick = onSearch, enabled = !busy) { Text("Retry product search") }
            }
            !configured -> Text("Product listings are unavailable. Browse the stores below for similar items.", style = MaterialTheme.typography.bodyMedium)
            snapshot == null -> OutlinedButton(onClick = onSearch, enabled = !busy) { Text("Find similar products") }
            snapshot.products.isEmpty() -> {
                Text("No purchasable listings were returned for this item. Try a marketplace search below.")
                TextButton(onClick = onSearch, enabled = !busy) { Text("Retry product search") }
            }
        }
        status.notice?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        if (!snapshot?.products.isNullOrEmpty()) {
            Text("Similar products · exact matches are not verified", style = MaterialTheme.typography.labelLarge)
            Text("${snapshot!!.provider} · ${if (snapshot.fetchedAtMillis > 0) DateFormat.getDateTimeInstance().format(Date(snapshot.fetchedAtMillis)) else "Saved results"}", style = MaterialTheme.typography.bodySmall)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
                items(snapshot.products, key = { it.url }) { product ->
                    ProductCard(product, product.url in savedUrls, { onOpen(product.url) }, { onFavorite(product) }, !busy, Modifier.width(268.dp))
                }
            }
            Text("Listed prices and availability may change. Confirm the item, size and Philippine delivery with the retailer.", style = MaterialTheme.typography.bodySmall)
            if (configured && !status.loading && status.error == null) TextButton(onClick = onSearch, enabled = !busy) { Text("Refresh products") }
        }
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Marketplace searches", style = MaterialTheme.typography.titleSmall)
                Text("These open search results, not individual product listings.", style = MaterialTheme.typography.bodySmall)
                ShoppingSearch.links(item).forEach { search ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { onOpen(search.url) }, modifier = Modifier.weight(1f)) { Text("Search on ${search.marketplace.removeSuffix(" Philippines")}") }
                        IconButton(onClick = { onSaveSearch(search) }, enabled = !busy) {
                            Icon(if (search.url in savedUrls) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder, "Save ${search.marketplace} search")
                        }
                    }
                }
                TextButton(onClick = onCopy) { Text("Copy keywords for TikTok Shop") }
            }
        }
        onVisualSearch?.let { action -> TextButton(onClick = action, enabled = !busy && !status.loading) { Text("Refine with a photo crop") } }
        HorizontalDivider(Modifier.padding(top = 8.dp))
    }
}

@Composable internal fun ShoppingSkeleton() {
    Card(Modifier.width(268.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.fillMaxWidth().height(180.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(16.dp)))
            repeat(3) { Box(Modifier.fillMaxWidth(if (it == 2) .6f else 1f).height(16.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(5.dp))) }
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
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
