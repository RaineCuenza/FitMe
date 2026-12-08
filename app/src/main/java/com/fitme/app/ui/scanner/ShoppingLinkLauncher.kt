package com.fitme.app.ui.scanner

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.net.toUri
import com.fitme.app.domain.scanner.ShoppingSearch

private fun browserProbe() = Intent(Intent.ACTION_VIEW, "https://example.com/".toUri())
    .addCategory(Intent.CATEGORY_BROWSABLE)

/** Query a neutral URL so a verified Shopee app link cannot hide the installed browsers. */
private fun browserPackages(context: Context): List<String> = context.packageManager
    .queryIntentActivities(browserProbe(), PackageManager.MATCH_DEFAULT_ONLY or PackageManager.GET_RESOLVED_FILTER)
    .filter { it.activityInfo.exported && it.filter?.countDataAuthorities() == 0 && it.filter?.countDataPaths() == 0 }
    .map { it.activityInfo.packageName }.distinct().sorted()

private fun hasInternetConnection(context: Context): Boolean {
    val connectivity = context.getSystemService(ConnectivityManager::class.java) ?: return false
    return connectivity.getNetworkCapabilities(connectivity.activeNetwork)
        ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
}

internal fun shopeeBrowserIntent(uri: Uri, packages: List<String>, defaultPackage: String?): Intent? {
    val browsers = packages.distinct()
    if (browsers.isEmpty()) return null
    fun intent(packageName: String) = Intent(Intent.ACTION_VIEW, uri)
        .addCategory(Intent.CATEGORY_BROWSABLE).setPackage(packageName)
    if (defaultPackage in browsers) return intent(defaultPackage!!)
    if (browsers.size == 1) return intent(browsers.single())
    return Intent.createChooser(intent(browsers.first()), "Open Shopee in a browser")
        .putExtra(Intent.EXTRA_INITIAL_INTENTS, browsers.drop(1).map(::intent).toTypedArray())
}

internal class ShoppingLinkLauncher(
    private val context: Context,
    private val online: () -> Boolean = { hasInternetConnection(context) },
    private val browsers: () -> List<String> = { browserPackages(context) },
    private val defaultBrowser: () -> String? = {
        context.packageManager.resolveActivity(browserProbe(), PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
    }
) {
    fun open(url: String, onError: (String) -> Unit) {
        if (!ShoppingSearch.safeWebUrl(url)) { onError("This shopping link is invalid."); return }
        if (!online()) {
            onError("You’re offline. Outfit suggestions still work. Connect to the internet and try again, or copy the link.")
            return
        }
        val uri = url.toUri()
        if (uri.host.equals("shopee.ph", ignoreCase = true) || uri.host?.endsWith(".shopee.ph", ignoreCase = true) == true) {
            try {
                val available = browsers()
                val preferred = defaultBrowser()
                val intent = shopeeBrowserIntent(uri, available, preferred)
                if (intent == null) {
                    onError("No browser is available. Install or enable a browser, or copy the search link.")
                    return
                }
                if (launch(intent)) return
                // The preferred browser may have been removed or restricted since discovery.
                val fallback = shopeeBrowserIntent(uri, available.filterNot { it == intent.`package` }, null)
                if (intent.action != Intent.ACTION_CHOOSER && fallback != null && launch(fallback)) return
            } catch (_: SecurityException) { /* Report a recoverable error below. */ }
            onError("A browser could not open Shopee. Try again or copy the search link.")
        } else {
            // Preserve Android's choice of handler for other saved retailer links.
            if (launch(Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE))) return
            if (launch(CustomTabsIntent.Builder().build().intent.setData(uri))) return
            onError("No app could open the link. Copy it to open on another device.")
        }
    }

    private fun launch(intent: Intent): Boolean = try {
        if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) { false }
      catch (_: SecurityException) { false }
}

internal fun openShoppingLink(context: Context, url: String, onError: (String) -> Unit) {
    ShoppingLinkLauncher(context).open(url, onError)
}
