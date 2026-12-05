package com.example

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import android.util.Base64
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.webkit.WebViewAssetLoader
import com.example.adhan.AdhanAlarmScheduler
import com.example.adhan.AdhanPlaybackService
import com.example.adhan.data.PrayerScheduleRepository
import com.example.ui.theme.EmeraldDeep
import com.example.ui.theme.ForestDark
import com.example.ui.theme.Ivory
import com.example.ui.theme.WarmGold
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

private const val LOCAL_APP_HOST = "appassets.androidplatform.net"
private const val LOCAL_APP_URL = "https://$LOCAL_APP_HOST/userApp.html"

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MasjidWebViewScreen(modifier: Modifier = Modifier) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val coroutineScope = rememberCoroutineScope()

  var webViewRef by remember { mutableStateOf<WebView?>(null) }
  var canGoBack by remember { mutableStateOf(false) }
  var loadProgress by remember { mutableIntStateOf(0) }
  var isPageLoading by remember { mutableStateOf(true) }
  var hasMainFrameError by remember { mutableStateOf(false) }

  var canScheduleExactAlarms by remember {
    mutableStateOf(AdhanAlarmScheduler.canScheduleExactAlarms(context))
  }
  var exactAlarmPromptDismissed by remember { mutableStateOf(false) }

  val playbackState by AdhanPlaybackService.playbackState.collectAsStateWithLifecycle()

  val notificationPermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { _ -> }

  LaunchedEffect(Unit) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      val granted =
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
          PackageManager.PERMISSION_GRANTED
      if (!granted) {
        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
      }
    }
  }

  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        val updatedExact = AdhanAlarmScheduler.canScheduleExactAlarms(context)
        canScheduleExactAlarms = updatedExact
        coroutineScope.launch(Dispatchers.IO) {
          PrayerScheduleRepository(context).syncFromFirestoreAndSchedule()
        }
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  val assetLoader = remember(context) {
    WebViewAssetLoader.Builder()
      .setDomain(LOCAL_APP_HOST)
      .addPathHandler("/", WebViewAssetLoader.AssetsPathHandler(context))
      .build()
  }

  val blobBridge = remember(context) { AndroidBlobDownloadBridge(context) }
  val prayerSyncBridge = remember(context) { AndroidPrayerSyncBridge(context) }

  BackHandler(enabled = canGoBack) {
    val webView = webViewRef ?: return@BackHandler
    webView.evaluateJavascript(
      """
      (function() {
        var lb = document.getElementById('gallery-lightbox');
        if (lb && !lb.hidden) {
          var closeBtn = document.getElementById('lightbox-close');
          if (closeBtn) closeBtn.click();
          return 'closed';
        }
        var menu = document.getElementById('mobile-menu');
        if (menu && menu.classList.contains('is-open')) {
          var menuBtn = document.getElementById('mobile-menu-toggle');
          if (menuBtn) menuBtn.click();
          return 'closed';
        }
        return 'navigate';
      })();
      """.trimIndent()
    ) { result ->
      if (result?.contains("closed") != true && webView.canGoBack()) {
        webView.goBack()
      }
    }
  }

  DisposableEffect(Unit) {
    onDispose {
      webViewRef?.apply {
        stopLoading()
        removeJavascriptInterface("AndroidBlobBridge")
        removeJavascriptInterface("AndroidPrayerSyncBridge")
        destroy()
      }
      webViewRef = null
    }
  }

  Box(modifier = modifier.fillMaxSize().background(ForestDark)) {
    Box(
      modifier =
        Modifier.fillMaxWidth()
          .windowInsetsTopHeight(WindowInsets.statusBars)
          .align(Alignment.TopCenter)
          .background(ForestDark)
    )

    Box(
      modifier =
        Modifier.fillMaxWidth()
          .windowInsetsBottomHeight(WindowInsets.navigationBars)
          .align(Alignment.BottomCenter)
          .background(Ivory)
    )

    Box(modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
      AndroidView(
        modifier = Modifier.fillMaxSize().testTag("masjid_webview"),
        factory = { ctx ->
          WebView(ctx).apply {
            layoutParams =
              ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
              )
            setBackgroundColor(android.graphics.Color.parseColor("#082F25"))
            overScrollMode = View.OVER_SCROLL_NEVER
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false

            settings.apply {
              javaScriptEnabled = true
              domStorageEnabled = true
              databaseEnabled = true
              useWideViewPort = true
              loadWithOverviewMode = true
              setSupportZoom(false)
              builtInZoomControls = false
              displayZoomControls = false
              mediaPlaybackRequiresUserGesture = false
              allowFileAccess = false
              allowContentAccess = false
              mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
              cacheMode = WebSettings.LOAD_DEFAULT
            }

            addJavascriptInterface(blobBridge, "AndroidBlobBridge")
            addJavascriptInterface(prayerSyncBridge, "AndroidPrayerSyncBridge")

            setDownloadListener { url, _, contentDisposition, mimeType, _ ->
              if (url.startsWith("blob:") || url.startsWith("data:")) {
                val safeName =
                  extractDownloadFileName(contentDisposition) ?: "masjid-e-ahle-bait-inquiry.png"
                val script =
                  """
                  (function() {
                    fetch('$url')
                      .then(function(res) { return res.blob(); })
                      .then(function(blob) {
                        var reader = new FileReader();
                        reader.onloadend = function() {
                          if (window.AndroidBlobBridge && reader.result) {
                            window.AndroidBlobBridge.saveBase64File(reader.result, '$safeName', '${mimeType ?: "image/png"}');
                          }
                        };
                        reader.readAsDataURL(blob);
                      })
                      .catch(function() {
                        if (window.AndroidBlobBridge) {
                          window.AndroidBlobBridge.notifySaveFailed();
                        }
                      });
                  })();
                  """.trimIndent()
                evaluateJavascript(script, null)
              } else {
                openExternalUri(ctx, Uri.parse(url))
              }
            }

            webChromeClient =
              object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                  loadProgress = newProgress
                  isPageLoading = newProgress < 100
                }
              }

            webViewClient =
              object : WebViewClient() {
                override fun shouldInterceptRequest(
                  view: WebView?,
                  request: WebResourceRequest,
                ): WebResourceResponse? {
                  return assetLoader.shouldInterceptRequest(request.url)
                }

                override fun shouldOverrideUrlLoading(
                  view: WebView?,
                  request: WebResourceRequest,
                ): Boolean {
                  val uri = request.url
                  val isLocalAppUrl = uri.scheme == "https" && uri.host == LOCAL_APP_HOST
                  if (isLocalAppUrl) {
                    return false
                  }
                  openExternalUri(ctx, uri)
                  return true
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                  super.onPageStarted(view, url, favicon)
                  hasMainFrameError = false
                  isPageLoading = true
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                  super.onPageFinished(view, url)
                  isPageLoading = false
                  canGoBack = view?.canGoBack() == true
                  view?.let { attachPrayerScheduleObserver(it) }
                }

                override fun doUpdateVisitedHistory(
                  view: WebView?,
                  url: String?,
                  isReload: Boolean,
                ) {
                  super.doUpdateVisitedHistory(view, url, isReload)
                  canGoBack = view?.canGoBack() == true
                }

                override fun onReceivedError(
                  view: WebView?,
                  request: WebResourceRequest,
                  error: WebResourceError,
                ) {
                  super.onReceivedError(view, request, error)
                  if (request.isForMainFrame) {
                    hasMainFrameError = true
                    isPageLoading = false
                  }
                }
              }

            webViewRef = this
            loadUrl(LOCAL_APP_URL)
          }
        },
        update = { view -> webViewRef = view },
      )

      AnimatedVisibility(
        visible = isPageLoading && loadProgress in 1..99 && !hasMainFrameError,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = Modifier.align(Alignment.TopCenter),
      ) {
        LinearProgressIndicator(
          progress = { loadProgress / 100f },
          modifier = Modifier.fillMaxWidth().height(2.5.dp),
          color = WarmGold,
          trackColor = EmeraldDeep.copy(alpha = 0.25f),
        )
      }

      AnimatedVisibility(
        visible = playbackState.isPlaying,
        enter = slideInVertically { -it } + fadeIn(),
        exit = slideOutVertically { -it } + fadeOut(),
        modifier = Modifier.align(Alignment.TopCenter).padding(top = 10.dp, start = 16.dp, end = 16.dp),
      ) {
        Surface(
          shape = RoundedCornerShape(24.dp),
          color = ForestDark.copy(alpha = 0.96f),
          border = BorderStroke(1.dp, WarmGold),
          shadowElevation = 6.dp,
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.GraphicEq,
              contentDescription = null,
              tint = WarmGold,
              modifier = Modifier.size(18.dp),
            )
            Text(
              text = stringResource(R.string.adhan_playing_banner, playbackState.prayerName),
              style = MaterialTheme.typography.labelLarge,
              color = Ivory,
            )
            Button(
              onClick = { AdhanPlaybackService.stop(context) },
              modifier = Modifier.testTag("stop_adhan_button"),
              colors = ButtonDefaults.buttonColors(containerColor = WarmGold, contentColor = ForestDark),
              shape = RoundedCornerShape(16.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.Stop,
                contentDescription = stringResource(R.string.adhan_action_stop),
                modifier = Modifier.size(16.dp),
              )
              Spacer(modifier = Modifier.width(4.dp))
              Text(text = stringResource(R.string.adhan_action_stop))
            }
          }
        }
      }

      AnimatedVisibility(
        visible =
          Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            !canScheduleExactAlarms &&
            !exactAlarmPromptDismissed &&
            !hasMainFrameError,
        enter = slideInVertically { it } + fadeIn(),
        exit = slideOutVertically { it } + fadeOut(),
        modifier =
          Modifier.align(Alignment.BottomCenter)
            .padding(start = 16.dp, end = 16.dp, bottom = 72.dp),
      ) {
        Surface(
          shape = RoundedCornerShape(16.dp),
          color = ForestDark.copy(alpha = 0.96f),
          border = BorderStroke(1.dp, WarmGold.copy(alpha = 0.65f)),
          shadowElevation = 8.dp,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.Alarm,
              contentDescription = null,
              tint = WarmGold,
              modifier = Modifier.size(24.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = stringResource(R.string.adhan_exact_alarm_title),
                style = MaterialTheme.typography.labelLarge,
                color = Ivory,
              )
              Text(
                text = stringResource(R.string.adhan_exact_alarm_message),
                style = MaterialTheme.typography.bodySmall,
                color = Ivory.copy(alpha = 0.8f),
              )
            }
            TextButton(onClick = { exactAlarmPromptDismissed = true }) {
              Text(
                text = stringResource(R.string.adhan_exact_alarm_later),
                color = Ivory.copy(alpha = 0.75f),
              )
            }
            Button(
              onClick = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                  val intent =
                    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                      data = Uri.parse("package:${context.packageName}")
                    }
                  runCatching { context.startActivity(intent) }
                }
              },
              modifier = Modifier.testTag("allow_exact_alarm_button"),
              colors = ButtonDefaults.buttonColors(containerColor = WarmGold, contentColor = ForestDark),
            ) {
              Text(text = stringResource(R.string.adhan_exact_alarm_allow))
            }
          }
        }
      }

      if (hasMainFrameError) {
        WebViewErrorOverlay(
          onRetry = {
            hasMainFrameError = false
            isPageLoading = true
            webViewRef?.loadUrl(LOCAL_APP_URL)
          },
          modifier = Modifier.fillMaxSize(),
        )
      }
    }
  }
}

private fun attachPrayerScheduleObserver(webView: WebView) {
  val script =
    """
    (function() {
      if (window.__androidAdhanSyncAttached) return;
      window.__androidAdhanSyncAttached = true;
      function pushScheduleToAndroid() {
        var grid = document.getElementById('prayer-grid');
        if (!grid || !window.AndroidPrayerSyncBridge) return;
        var cards = Array.prototype.slice.call(grid.querySelectorAll('.prayer-card'));
        if (!cards.length) return;
        var list = cards.map(function(card, idx) {
          var id = card.getAttribute('data-prayer') || ('prayer_' + idx);
          var nameEl = card.querySelector('.prayer-name');
          var adhanEl = card.querySelector('.prayer-time');
          var arabicEl = card.querySelector('.prayer-arabic');
          var catEl = card.querySelector('.prayer-category-label');
          var catText = catEl ? catEl.textContent.trim().toLowerCase() : 'daily';
          var category = catText.indexOf('jummah') !== -1 ? 'jummah' : (catText.indexOf('eid') !== -1 ? 'eid' : 'daily');
          return {
            id: id,
            name: nameEl ? nameEl.textContent.trim() : id,
            arabicLabel: arabicEl ? arabicEl.textContent.trim() : '',
            category: category,
            adhan: adhanEl ? adhanEl.textContent.trim() : '',
            sortOrder: idx + 1
          };
        });
        window.AndroidPrayerSyncBridge.onPrayersUpdated(JSON.stringify(list));
      }
      var debounceTimer = null;
      function schedulePushToAndroid() {
        if (debounceTimer) clearTimeout(debounceTimer);
        debounceTimer = setTimeout(pushScheduleToAndroid, 250);
      }
      var grid = document.getElementById('prayer-grid');
      if (grid && typeof MutationObserver !== 'undefined') {
        var obs = new MutationObserver(function() { schedulePushToAndroid(); });
        obs.observe(grid, { childList: true, subtree: true, characterData: true });
      }
      schedulePushToAndroid();
    })();
    """.trimIndent()
  webView.evaluateJavascript(script, null)
}

@Composable
private fun WebViewErrorOverlay(onRetry: () -> Unit, modifier: Modifier = Modifier) {
  Column(
    modifier = modifier.background(ForestDark).padding(horizontal = 32.dp),
    verticalArrangement = Arrangement.Center,
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Icon(
      imageVector = Icons.Rounded.WifiOff,
      contentDescription = stringResource(R.string.error_page_load_title),
      tint = WarmGold,
      modifier = Modifier.size(56.dp),
    )
    Spacer(modifier = Modifier.height(16.dp))
    Text(
      text = stringResource(R.string.error_page_load_title),
      style = MaterialTheme.typography.headlineSmall,
      color = Ivory,
      textAlign = TextAlign.Center,
    )
    Spacer(modifier = Modifier.height(8.dp))
    Text(
      text = stringResource(R.string.error_page_load_message),
      style = MaterialTheme.typography.bodyMedium,
      color = Ivory.copy(alpha = 0.8f),
      textAlign = TextAlign.Center,
    )
    Spacer(modifier = Modifier.height(24.dp))
    Button(
      onClick = onRetry,
      modifier = Modifier.testTag("reload_webview_button"),
      colors = ButtonDefaults.buttonColors(containerColor = WarmGold, contentColor = ForestDark),
    ) {
      Icon(
        imageVector = Icons.Rounded.Refresh,
        contentDescription = null,
        modifier = Modifier.size(18.dp),
      )
      Spacer(modifier = Modifier.size(8.dp))
      Text(text = stringResource(R.string.action_retry))
    }
  }
}

private fun openExternalUri(context: Context, uri: Uri) {
  try {
    val intent =
      Intent(Intent.ACTION_VIEW, uri).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
    context.startActivity(intent)
  } catch (_: ActivityNotFoundException) {
    Toast.makeText(context, R.string.error_no_app_for_link, Toast.LENGTH_SHORT).show()
  }
}

private fun extractDownloadFileName(contentDisposition: String?): String? {
  if (contentDisposition.isNullOrBlank()) return null
  val match = Regex("filename=\"?([^\";]+)\"?").find(contentDisposition)
  return match?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
}

private class AndroidPrayerSyncBridge(context: Context) {
  private val repository = PrayerScheduleRepository(context.applicationContext)
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  @JavascriptInterface
  fun onPrayersUpdated(prayersJson: String) {
    scope.launch { repository.saveFromWebViewJsonAndSchedule(prayersJson) }
  }
}

private class AndroidBlobDownloadBridge(private val context: Context) {

  @JavascriptInterface
  fun saveBase64File(dataUrl: String, fileName: String, mimeType: String) {
    val cleanFileName = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
    val resolvedMime = mimeType.ifBlank { "image/png" }
    val base64Payload = dataUrl.substringAfter(",", dataUrl)

    val saved =
      runCatching {
        val bytes = Base64.decode(base64Payload, Base64.DEFAULT)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
          val values =
            ContentValues().apply {
              put(MediaStore.Downloads.DISPLAY_NAME, cleanFileName)
              put(MediaStore.Downloads.MIME_TYPE, resolvedMime)
              put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            }
          val resolver = context.contentResolver
          val uri =
            resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
              ?: return@runCatching false
          resolver.openOutputStream(uri)?.use { out -> out.write(bytes) }
            ?: return@runCatching false
          true
        } else {
          val dir =
            context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
          if (!dir.exists()) dir.mkdirs()
          val outFile = File(dir, cleanFileName)
          FileOutputStream(outFile).use { out -> out.write(bytes) }
          true
        }
      }.getOrDefault(false)

    android.os.Handler(android.os.Looper.getMainLooper()).post {
      val msgRes = if (saved) R.string.inquiry_card_saved else R.string.inquiry_card_save_failed
      Toast.makeText(context, msgRes, Toast.LENGTH_SHORT).show()
    }
  }

  @JavascriptInterface
  fun notifySaveFailed() {
    android.os.Handler(android.os.Looper.getMainLooper()).post {
      Toast.makeText(context, R.string.inquiry_card_save_failed, Toast.LENGTH_SHORT).show()
    }
  }
}
