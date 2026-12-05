package com.example.adhan

import android.app.ForegroundServiceStartNotAllowedException
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AdhanPlaybackState(
  val isPlaying: Boolean = false,
  val prayerName: String = "",
  val adhanTime: String = "",
)

class AdhanPlaybackService : Service() {

  private var mediaPlayer: MediaPlayer? = null
  private var wakeLock: PowerManager.WakeLock? = null
  private var audioManager: AudioManager? = null
  private var audioFocusRequest: AudioFocusRequest? = null

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onCreate() {
    super.onCreate()
    audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
    ensureNotificationChannel(this)
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    if (intent?.action == ACTION_STOP) {
      stopPlaybackAndSelf()
      return START_NOT_STICKY
    }

    val prayerId = intent?.getStringExtra(EXTRA_PRAYER_ID).orEmpty()
    val prayerName = intent?.getStringExtra(EXTRA_PRAYER_NAME).orEmpty().ifBlank { "Prayer" }
    val adhanTime = intent?.getStringExtra(EXTRA_ADHAN_TIME).orEmpty()

    val notification = buildNotification(prayerName, adhanTime)
    try {
      val serviceType =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
          ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        } else {
          0
        }
      ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, serviceType)
    } catch (e: Exception) {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        e is ForegroundServiceStartNotAllowedException
      ) {
        stopSelf()
        return START_NOT_STICKY
      }
    }

    startAdhanAudio(prayerId, prayerName, adhanTime)
    return START_NOT_STICKY
  }

  private fun startAdhanAudio(prayerId: String, prayerName: String, adhanTime: String) {
    releaseMediaResources()
    acquirePlaybackWakeLock()
    requestPlaybackAudioFocus()

    val rawResId = AdhanAudioResolver.resolveRawResId(this, prayerId, prayerName)
    val afd =
      runCatching { resources.openRawResourceFd(rawResId) }.getOrNull()
        ?: run {
          stopPlaybackAndSelf()
          return
        }

    try {
      val player =
        MediaPlayer().apply {
          setAudioAttributes(
            AudioAttributes.Builder()
              .setUsage(AudioAttributes.USAGE_ALARM)
              .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
              .build()
          )
          setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
          isLooping = false
          setOnPreparedListener { mp ->
            _playbackState.value =
              AdhanPlaybackState(isPlaying = true, prayerName = prayerName, adhanTime = adhanTime)
            mp.start()
          }
          setOnCompletionListener {
            stopPlaybackAndSelf()
          }
          setOnErrorListener { _, _, _ ->
            stopPlaybackAndSelf()
            true
          }
          prepareAsync()
        }
      afd.close()
      mediaPlayer = player
    } catch (_: Exception) {
      runCatching { afd.close() }
      stopPlaybackAndSelf()
    }
  }

  private fun buildNotification(prayerName: String, adhanTime: String): Notification {
    val contentIntent =
      PendingIntent.getActivity(
        this,
        101,
        Intent(this, MainActivity::class.java).apply {
          flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val stopIntent =
      PendingIntent.getService(
        this,
        102,
        Intent(this, AdhanPlaybackService::class.java).apply { action = ACTION_STOP },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val title = getString(R.string.adhan_notification_title, prayerName)
    val body =
      if (adhanTime.isNotBlank()) {
        getString(R.string.adhan_notification_body, adhanTime)
      } else {
        getString(R.string.app_name)
      }

    return NotificationCompat.Builder(this, CHANNEL_ID)
      .setSmallIcon(R.mipmap.ic_launcher)
      .setContentTitle(title)
      .setContentText(body)
      .setCategory(NotificationCompat.CATEGORY_ALARM)
      .setPriority(NotificationCompat.PRIORITY_HIGH)
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .setContentIntent(contentIntent)
      .addAction(0, getString(R.string.adhan_action_stop), stopIntent)
      .build()
  }

  private fun acquirePlaybackWakeLock() {
    val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
    val lock =
      pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AhleBait:AdhanPlaybackWakeLock").apply {
        setReferenceCounted(false)
        acquire(10 * 60 * 1000L)
      }
    wakeLock = lock
  }

  private fun requestPlaybackAudioFocus() {
    val am = audioManager ?: return
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val req =
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
          .setAudioAttributes(
            AudioAttributes.Builder()
              .setUsage(AudioAttributes.USAGE_ALARM)
              .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
              .build()
          )
          .setAcceptsDelayedFocusGain(false)
          .build()
      audioFocusRequest = req
      am.requestAudioFocus(req)
    } else {
      @Suppress("DEPRECATION")
      am.requestAudioFocus(null, AudioManager.STREAM_ALARM, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
    }
  }

  private fun releaseMediaResources() {
    mediaPlayer?.let { player ->
      runCatching {
        if (player.isPlaying) {
          player.stop()
        }
      }
      runCatching { player.reset() }
      runCatching { player.release() }
    }
    mediaPlayer = null

    audioFocusRequest?.let { req ->
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        runCatching { audioManager?.abandonAudioFocusRequest(req) }
      }
    }
    audioFocusRequest = null

    wakeLock?.let { lock ->
      if (lock.isHeld) {
        runCatching { lock.release() }
      }
    }
    wakeLock = null
  }

  private fun stopPlaybackAndSelf() {
    _playbackState.value = AdhanPlaybackState()
    releaseMediaResources()
    ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    stopSelf()
  }

  override fun onDestroy() {
    _playbackState.value = AdhanPlaybackState()
    releaseMediaResources()
    super.onDestroy()
  }

  companion object {
    const val CHANNEL_ID = "adhan_playback_channel"
    const val NOTIFICATION_ID = 7001
    const val ACTION_PLAY = "com.example.adhan.ACTION_PLAY"
    const val ACTION_STOP = "com.example.adhan.ACTION_STOP"
    const val EXTRA_PRAYER_ID = "extra_prayer_id"
    const val EXTRA_PRAYER_NAME = "extra_prayer_name"
    const val EXTRA_ADHAN_TIME = "extra_adhan_time"

    private val _playbackState = MutableStateFlow(AdhanPlaybackState())
    val playbackState: StateFlow<AdhanPlaybackState> = _playbackState.asStateFlow()

    fun ensureNotificationChannel(context: Context) {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
          val channel =
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.adhan_channel_name),
                NotificationManager.IMPORTANCE_HIGH,
              )
              .apply {
                description = context.getString(R.string.adhan_channel_description)
                setSound(null, null)
                enableVibration(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
              }
          manager.createNotificationChannel(channel)
        }
      }
    }

    fun stop(context: Context) {
      val intent = Intent(context, AdhanPlaybackService::class.java).apply { action = ACTION_STOP }
      context.startService(intent)
    }
  }
}
