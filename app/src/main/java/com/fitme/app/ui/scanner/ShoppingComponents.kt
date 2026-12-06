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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import java.net.URI

object ShopeeSearch {
    fun keywords(item: com.fitme.app.data.local.ClothingItemEntity): String {
        val type = GarmentType.fromCatalog(item)
        val name = item.name.trim()
        val typeWords = if (type.aliases.any { name.contains(it, true) }) "" else type.title
        return listOf(item.color, name, typeWords).flatMap { it.split(Regex("\\s+")) }
            .filter(String::isNotBlank).distinctBy(String::lowercase).joinToString(" ")
    }

    fun uri(keywords: String): android.net.Uri = android.net.Uri.Builder().scheme("https").authority("shopee.ph")
        .appendPath("search").appendQueryParameter("keyword", keywords.trim().take(200)).build()
}

internal fun openShoppingLink(context: Context, url: String, onError: (String) -> Unit) {
    if (!ShoppingSearch.safeWebUrl(url)) { onError("This shopping link is invalid."); return }
    val uri = url.toUri()
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE))
        return
    } catch (_: ActivityNotFoundException) { /* Try a browser below. */ }
      catch (_: SecurityException) { /* The selected handler is restricted. */ }
    try { CustomTabsIntent.Builder().build().launchUrl(context, uri) }
    catch (_: ActivityNotFoundException) { onError("No app could open the link. Copy it to open on another device.") }
    catch (_: SecurityException) { onError("Your device could not open this link. You can copy it instead.") }
}

@Composable
internal fun ShopeeButton(keywords: String) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val url = androidx.compose.runtime.remember(keywords) { ShopeeSearch.uri(keywords).toString() }
    var error by androidx.compose.runtime.remember(url) { androidx.compose.runtime.mutableStateOf<String?>(null) }
    TextButton(onClick = { openShoppingLink(context, url) { error = it } }) { Text("Find on Shopee") }
    error?.let { message ->
        AlertDialog(onDismissRequest = { error = null }, title = { Text("Shopping link unavailable") }, text = { Text(message) },
            confirmButton = { TextButton(onClick = {
                context.getSystemService(android.content.ClipboardManager::class.java)
                    ?.setPrimaryClip(android.content.ClipData.newPlainText("Shopee search",url))
                error = null
            }) { Text("Copy link") } },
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
