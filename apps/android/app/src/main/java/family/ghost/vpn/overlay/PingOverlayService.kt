package family.ghost.vpn.overlay

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.wireguard.android.backend.Tunnel
import family.ghost.vpn.MainActivity
import family.ghost.vpn.R
import family.ghost.vpn.data.ProfileStore
import family.ghost.vpn.vpn.TunnelController
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.math.abs

/**
 * Gaming ping overlay: a small glass pill that floats over games and shows the live ping
 * to the London server. Drag it anywhere; long-press to close.
 */
class PingOverlayService : Service() {
    private var view: View? = null
    private var label: TextView? = null
    private var dot: TextView? = null
    @Volatile private var running = false
    private val main = Handler(Looper.getMainLooper())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            ProfileStore(this).overlay = false
            stopSelf()
            return START_NOT_STICKY
        }
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        startInForeground()
        if (view == null) addView()
        if (!running) loop()
        ProfileStore(this).overlayUsed = true
        return START_STICKY
    }

    private fun startInForeground() {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) manager.createNotificationChannel(NotificationChannel("overlay", "Ping overlay", NotificationManager.IMPORTANCE_MIN))
        val stop = PendingIntent.getService(this, 21, Intent(this, PingOverlayService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        val open = PendingIntent.getActivity(this, 22, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val notification: Notification = NotificationCompat.Builder(this, "overlay")
            .setSmallIcon(R.drawable.ic_stat_ghost)
            .setContentTitle("Ping overlay is on")
            .setContentText("Drag the pill anywhere. Long-press it to close.")
            .setContentIntent(open)
            .addAction(R.drawable.ic_stat_ghost, "Close overlay", stop)
            .setOngoing(true)
            .build()
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, 31, notification, type)
    }

    private fun dp(value: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics)

    @SuppressLint("ClickableViewAccessibility", "SetTextI18n")
    private fun addView() {
        val wm = getSystemService(WindowManager::class.java)
        val pill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12f).toInt(), dp(7f).toInt(), dp(14f).toInt(), dp(7f).toInt())
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(0xD9161A2B.toInt(), 0xD91E1530.toInt())).apply {
                cornerRadius = dp(22f)
                setStroke(dp(1f).toInt(), 0x667CF2C5)
            }
            elevation = dp(6f)
            contentDescription = "GhostVPN ping overlay"
        }
        val d = TextView(this).apply { text = "●"; setTextColor(0xFF7CF2C5.toInt()); setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f) }
        val t = TextView(this).apply {
            text = "  — ms"
            setTextColor(Color.WHITE)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        }
        val tag = TextView(this).apply { text = "  LDN"; setTextColor(0x99FFFFFF.toInt()); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f) }
        pill.addView(d); pill.addView(t); pill.addView(tag)
        val type = if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(16f).toInt(); y = dp(90f).toInt()
        }
        var startX = 0; var startY = 0; var touchX = 0f; var touchY = 0f; var moved = false
        val closeOnHold = Runnable { ProfileStore(this).overlay = false; stopSelf() }
        pill.setOnTouchListener { v, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = params.x; startY = params.y; touchX = e.rawX; touchY = e.rawY; moved = false
                    main.postDelayed(closeOnHold, 900)
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - touchX; val dy = e.rawY - touchY
                    if (abs(dx) > 8 || abs(dy) > 8) { moved = true; main.removeCallbacks(closeOnHold) }
                    params.x = startX + dx.toInt(); params.y = startY + dy.toInt()
                    try { wm.updateViewLayout(v, params) } catch (_: Exception) {}
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> main.removeCallbacks(closeOnHold)
            }
            true
        }
        wm.addView(pill, params)
        view = pill; label = t; dot = d
    }

    private fun loop() {
        running = true
        thread(name = "ghostvpn-overlay") {
            val controller = TunnelController.get(this)
            while (running) {
                val up = controller.state() == Tunnel.State.UP
                val ms = if (up) ping("10.8.0.1") else null
                main.post { render(up, ms) }
                Thread.sleep(1500)
            }
        }
    }

    @SuppressLint("SetTextI18n")
    private fun render(up: Boolean, ms: Int?) {
        val color = when {
            !up -> 0xFFFF7A7A.toInt()
            ms == null -> 0xFFFFC857.toInt()
            ms < 60 -> 0xFF7CF2C5.toInt()
            ms < 120 -> 0xFFFFC857.toInt()
            else -> 0xFFFF7A7A.toInt()
        }
        dot?.setTextColor(color)
        label?.text = when { !up -> "  VPN off"; ms == null -> "  … ms"; else -> "  $ms ms" }
    }

    override fun onDestroy() {
        running = false
        try { view?.let { getSystemService(WindowManager::class.java).removeView(it) } } catch (_: Exception) {}
        view = null
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "family.ghost.vpn.OVERLAY_STOP"

        fun start(context: Context) {
            val intent = Intent(context, PingOverlayService::class.java)
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent) else context.startService(intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, PingOverlayService::class.java))
        }

        fun ping(host: String): Int? {
            try {
                val process = ProcessBuilder("/system/bin/ping", "-c", "1", "-W", "1", host).start()
                if (process.waitFor(2, TimeUnit.SECONDS) && process.exitValue() == 0) {
                    val out = process.inputStream.bufferedReader().readText()
                    Regex("time[=<]([0-9.]+)").find(out)?.groupValues?.get(1)?.toFloat()?.toInt()?.let { return it.coerceAtLeast(1) }
                } else {
                    process.destroy()
                }
            } catch (_: Exception) {
            }
            return try {
                Socket().use { s ->
                    val start = System.nanoTime()
                    s.connect(InetSocketAddress(host, 53), 2000)
                    ((System.nanoTime() - start) / 1_000_000).toInt().coerceAtLeast(1)
                }
            } catch (_: Exception) {
                null
            }
        }
    }
}
