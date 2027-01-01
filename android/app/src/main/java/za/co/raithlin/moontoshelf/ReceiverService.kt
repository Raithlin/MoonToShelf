package za.co.raithlin.moontoshelf

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import bridge.Bridge
import bridge.Listener
import bridge.Server
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import za.co.raithlin.moontoshelf.ui.ReceiverUiState
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/** Explicitly user-started only. Process death requires a fresh user start; no automatic restart. */
class ReceiverService : Service() {
    private val main = Handler(Looper.getMainLooper())
    // This executor owns the Go server, including potentially 35-second shutdowns.
    // Listener callbacks commit directly on Go's callback thread and never wait for this executor.
    private val worker = Executors.newSingleThreadScheduledExecutor()
    private val generation = AtomicLong()
    private var destroyed = false // Main-thread only.
    private var latestStartId = 0 // Main-thread only.
    private var server: Server? = null // Worker only.

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Local receiver", NotificationManager.IMPORTANCE_LOW))
        worker.scheduleWithFixedDelay({
            val token = generation.get()
            if (server != null) {
                try { publishStats(token) } catch (_: Exception) { fail(token) }
            }
        }, 1, 1, TimeUnit.SECONDS)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        latestStartId = startId
        val token = generation.incrementAndGet()
        when (intent?.action) {
            ACTION_START -> {
                try {
                    startForeground(NOTIFICATION, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
                    worker.execute {
                        if (generation.get() != token) return@execute
                        try {
                            if (server == null) {
                                val app = application as MoonToShelfApplication
                                val settings = app.settings.snapshot()
                                server = Bridge.start(File(filesDir, "receiver").absolutePath,
                                    app.settings.localUsername, app.settings.receiverPassword(), settings.port.toLong(),
                                    object : Listener {
                                        override fun onPosition(path: String, payload: String, receivedAtMillis: Long) {
                                            try { app.repository.observe(path, payload, receivedAtMillis) }
                                            catch (_: Exception) { throw Exception("Local observation could not be committed") }
                                        }
                                    })
                            }
                            publishStats(token)
                        } catch (_: Exception) { fail(token) }
                    }
                } catch (_: Exception) {
                    worker.execute { fail(token) }
                }
            }
            else -> worker.execute {
                // Do not skip a stop when a later start is queued: close before rebinding.
                val stopped = closeServer()
                publish(token, ReceiverUiState(error = if (stopped) null else "Receiver shutdown did not finish cleanly"), finish = true)
            }
        }
        return START_NOT_STICKY
    }

    private fun publishStats(token: Long) {
        val current = server ?: return
        val stats = JSONObject(current.statsJSON())
        if (!stats.getBoolean("running")) { fail(token); return }
        publish(token, ReceiverUiState(true, "http://127.0.0.1:${stats.getInt("port")}/dav",
            stats.getLong("receipts"), uploadError(stats.optBoolean("storageLimited"), stats.getLong("failures"))))
    }

    private fun fail(token: Long) {
        closeServer()
        publish(token, ReceiverUiState(error = "Local receiver unavailable. Check the port and start it again."), finish = true)
    }

    private fun closeServer(): Boolean {
        val current = server
        server = null
        return try { current?.stop(); true } catch (_: Exception) { false }
    }

    private fun publish(token: Long, value: ReceiverUiState, finish: Boolean = false) {
        main.post {
            if (!destroyed && generation.get() == token) {
                mutableState.value = value
                if (finish) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelfResult(latestStartId)
                }
            }
        }
    }

    private fun notification(): Notification {
        val content = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, ReceiverService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_moon_shelf)
            .setContentTitle("MoonToShelf receiver")
            .setContentText("Local uploads enabled. Stop when finished.")
            .setContentIntent(content)
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .addAction(Notification.Action.Builder(null, "Stop", stop).build())
            .build()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        destroyed = true
        generation.incrementAndGet()
        mutableState.value = ReceiverUiState(error = mutableState.value.error)
        // Never block Android's main thread, including framework/task-manager stops.
        worker.execute { closeServer() }
        worker.shutdown() // Cancels periodic tasks, but drains the queued close operation.
        super.onDestroy()
    }

    companion object {
        internal fun uploadError(storageLimited: Boolean, failures: Long): String? =
            when {
                storageLimited -> "Receiver storage limit reached. Stop the receiver and save a library backup. Retrying will not free space; existing history has been kept."
                failures > 0 -> "A local upload failed; retry from Moon+ Reader"
                else -> null
            }

        const val ACTION_START = "za.co.raithlin.moontoshelf.receiver.START"
        const val ACTION_STOP = "za.co.raithlin.moontoshelf.receiver.STOP"
        private const val CHANNEL = "local-receiver"
        private const val NOTIFICATION = 1
        private val mutableState = MutableStateFlow(ReceiverUiState())
        val state: StateFlow<ReceiverUiState> = mutableState.asStateFlow()
    }
}
