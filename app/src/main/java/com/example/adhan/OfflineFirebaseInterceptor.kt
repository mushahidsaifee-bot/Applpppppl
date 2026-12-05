package com.example.adhan

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.webkit.WebResourceResponse
import androidx.webkit.WebViewAssetLoader
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets

object OfflineFirebaseInterceptor {
  private const val LOCAL_APP_HOST = "appassets.androidplatform.net"
  private const val GSTATIC_HOST = "www.gstatic.com"
  private const val FONTS_CSS_HOST = "fonts.googleapis.com"
  private const val FONTS_STATIC_HOST = "fonts.gstatic.com"

  private const val HIDE_OFFLINE_STYLE =
    "<style id=\"android-offline-hide\">#offline-banner{display:none!important;}</style></head>"

  private const val FIREBASE_APP_SHIM_JS =
    """
window.__androidBootedOffline = true;
export function initializeApp(config) {
  return { name: "[DEFAULT]", options: config || {} };
}
"""

  private const val FIREBASE_FIRESTORE_SHIM_JS =
    """
export function getFirestore(app, databaseId) {
  return { app: app || null, databaseId: databaseId || "(default)" };
}
export function doc(db, col, id) {
  var path = [col, id].filter(Boolean).join("/");
  return { __type: "doc", path: path };
}
export function collection(db, col) {
  return { __type: "collection", path: col || "" };
}
export function orderBy() {
  return { __type: "orderBy" };
}
export function limit() {
  return { __type: "limit" };
}
export function query(target) {
  return target;
}
export function getDocFromServer() {
  return Promise.resolve({ exists: function() { return false; }, data: function() { return null; } });
}
export function onSnapshot(target, onNext) {
  try {
    var bridge = window.AndroidMasjidDataBridge;
    if (bridge && target && target.path === "prayers") {
      var list = JSON.parse(bridge.getCachedPrayersJson() || "[]");
      onNext({
        docs: list.map(function(item) {
          return { id: item.id, data: function() { return item; } };
        })
      });
    } else if (bridge && target && target.path === "leadership") {
      var leaders = JSON.parse(bridge.getCachedLeadershipJson() || "[]");
      onNext({
        docs: leaders.map(function(item) {
          return { id: item.id, data: function() { return item; } };
        })
      });
    } else if (bridge && target && target.path === "siteSettings/main") {
      var raw = bridge.getCachedSiteSettingsJson() || "";
      if (raw) {
        var settingsObj = JSON.parse(raw);
        onNext({ exists: function() { return true; }, data: function() { return settingsObj; } });
      } else {
        onNext({ exists: function() { return false; }, data: function() { return null; } });
      }
    }
  } catch (e) {
    // Keep default fallback gracefully if cache is empty
  }
  return function() {};
}
"""

  fun isInternetAvailable(context: Context): Boolean {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
      ?: return false
    val network = cm.activeNetwork ?: return false
    val caps = cm.getNetworkCapabilities(network) ?: return false
    return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
      caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
  }

  fun intercept(
    context: Context,
    url: Uri,
    assetLoader: WebViewAssetLoader,
    onBootedWithOfflineShim: () -> Unit,
  ): WebResourceResponse? {
    val host = url.host.orEmpty()
    val path = url.path.orEmpty()

    if (host == LOCAL_APP_HOST && path == "/userApp.html") {
      return serveMainHtmlWithoutOfflineBanner(context)
    }

    if (host == LOCAL_APP_HOST) {
      return assetLoader.shouldInterceptRequest(url)
    }

    if (!isInternetAvailable(context)) {
      if (host == GSTATIC_HOST && path.startsWith("/firebasejs/")) {
        if (path.endsWith("/firebase-app.js")) {
          onBootedWithOfflineShim()
          return jsResponse(FIREBASE_APP_SHIM_JS)
        }
        if (path.endsWith("/firebase-firestore.js")) {
          onBootedWithOfflineShim()
          return jsResponse(FIREBASE_FIRESTORE_SHIM_JS)
        }
      }
      if (host == FONTS_CSS_HOST) {
        return WebResourceResponse(
          "text/css",
          "utf-8",
          200,
          "OK",
          mapOf("Access-Control-Allow-Origin" to "*"),
          ByteArrayInputStream("/* offline */".toByteArray(StandardCharsets.UTF_8)),
        )
      }
      if (host == FONTS_STATIC_HOST) {
        return WebResourceResponse("font/woff2", "utf-8", 404, "Not Found", emptyMap(), ByteArrayInputStream(ByteArray(0)))
      }
    }

    return null
  }

  private fun serveMainHtmlWithoutOfflineBanner(context: Context): WebResourceResponse? {
    val html =
      runCatching {
        context.assets.open("userApp.html").bufferedReader(StandardCharsets.UTF_8).use {
          it.readText()
        }
      }.getOrNull() ?: return null

    val patched =
      if (html.contains("</head>", ignoreCase = true)) {
        html.replaceFirst("</head>", HIDE_OFFLINE_STYLE, ignoreCase = true)
      } else {
        html
      }

    return WebResourceResponse(
      "text/html",
      "utf-8",
      200,
      "OK",
      mapOf("Cache-Control" to "no-store"),
      ByteArrayInputStream(patched.toByteArray(StandardCharsets.UTF_8)),
    )
  }

  private fun jsResponse(js: String): WebResourceResponse {
    return WebResourceResponse(
      "application/javascript",
      "utf-8",
      200,
      "OK",
      mapOf(
        "Access-Control-Allow-Origin" to "*",
        "Cache-Control" to "no-store",
      ),
      ByteArrayInputStream(js.trimStart().toByteArray(StandardCharsets.UTF_8)),
    )
  }
}
