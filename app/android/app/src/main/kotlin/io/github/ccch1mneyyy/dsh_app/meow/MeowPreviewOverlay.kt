package io.github.ccch1mneyyy.dsh_app.meow

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Native floating window for the MAA Meow game. It connects to the helper's local
 * JPEG preview stream and draws with the app's own window permission, so the game
 * display can stay in the background while this app mirrors it at native speed.
 */
object MeowPreviewOverlay {
    private const val HOST = "127.0.0.1"
    private const val PORT = 18790
    private val main = Handler(Looper.getMainLooper())
    private val running = AtomicBoolean(false)
    private var window: View? = null
    private var picture: View? = null
    @Volatile private var latestFrame: Bitmap? = null
    private var manager: WindowManager? = null
    @Volatile private var socket: Socket? = null

    fun toggle(activity: Activity) {
        if (window != null) {
            close()
            return
        }
        if (!Settings.canDrawOverlays(activity)) {
            Toast.makeText(activity, "请先允许显示在其他应用上层", Toast.LENGTH_SHORT).show()
            return
        }
        open(activity.applicationContext)
    }

    private fun open(context: Context) {
        val wm = context.getSystemService(WindowManager::class.java)
        val density = context.resources.displayMetrics.density
        val screenWidth = context.resources.displayMetrics.widthPixels
        val width = minOf((420 * density).toInt(), (screenWidth * 0.86f).toInt())
        val header = (36 * density).toInt()
        val pictureHeight = width * 9 / 16
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF152331.toInt())
        }
        val bar = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        val heading = TextView(context).apply {
            text = "MAA Meow 游戏窗口"
            setTextColor(Color.WHITE)
            textSize = 13f
            gravity = Gravity.CENTER_VERTICAL
            setPadding((10 * density).toInt(), 0, (10 * density).toInt(), 0)
        }
        val closeButton = TextView(context).apply {
            text = "关闭"
            setTextColor(Color.WHITE)
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding((12 * density).toInt(), 0, (12 * density).toInt(), 0)
            setOnClickListener { close() }
        }
        bar.addView(heading, LinearLayout.LayoutParams(0, header, 1f))
        bar.addView(closeButton, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, header))
        val view = object : View(context) {
            private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
            override fun onDraw(canvas: Canvas) {
                canvas.drawColor(Color.BLACK)
                val b = latestFrame ?: return
                val scale = minOf(canvas.width / b.width.toFloat(), canvas.height / b.height.toFloat())
                val w = b.width * scale
                val h = b.height * scale
                val left = (canvas.width - w) / 2f
                val top = (canvas.height - h) / 2f
                canvas.drawBitmap(b, null, Rect(left.toInt(), top.toInt(), (left + w).toInt(), (top + h).toInt()), paint)
            }
        }
        box.addView(bar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, header))
        box.addView(view, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, pictureHeight))
        val lp = WindowManager.LayoutParams(
            width, header + pictureHeight,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.OPAQUE,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (16 * density).toInt()
            y = (90 * density).toInt()
            title = "MAA Meow Game Preview"
        }
        var downX = 0f
        var downY = 0f
        var baseX = 0
        var baseY = 0
        heading.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    baseX = lp.x
                    baseY = lp.y
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    lp.x = baseX + (event.rawX - downX).toInt()
                    lp.y = baseY + (event.rawY - downY).toInt()
                    wm.updateViewLayout(box, lp)
                    true
                }
                else -> true
            }
        }
        wm.addView(box, lp)
        window = box
        picture = view
        manager = wm
        running.set(true)
        Thread({ stream() }, "meow-preview").start()
    }

    fun close() {
        running.set(false)
        try { socket?.close() } catch (_: Throwable) {}
        socket = null
        val box = window
        val wm = manager
        window = null
        picture = null
        latestFrame = null
        manager = null
        main.post { if (box != null && wm != null) runCatching { wm.removeViewImmediate(box) } }
    }

    private fun stream() {
        while (running.get()) {
            try {
                val s = Socket()
                s.tcpNoDelay = true
                s.connect(InetSocketAddress(HOST, PORT), 800)
                socket = s
                DataInputStream(BufferedInputStream(s.getInputStream())).use { input ->
                    val pixels = ByteArray(200_000)
                    while (running.get()) {
                        val size = input.readInt()
                        if (size <= 0 || size > pixels.size) break
                        input.readFully(pixels, 0, size)
                        val frame = BitmapFactory.decodeByteArray(pixels, 0, size)
                        if (frame != null) main.post {
                            if (running.get()) {
                                latestFrame = frame
                                picture?.invalidate()
                            }
                        }
                    }
                }
            } catch (_: Throwable) {
            } finally {
                try { socket?.close() } catch (_: Throwable) {}
                socket = null
            }
            if (running.get()) try {
                Thread.sleep(800)
            } catch (_: InterruptedException) {
                break
            }
        }
    }
}
