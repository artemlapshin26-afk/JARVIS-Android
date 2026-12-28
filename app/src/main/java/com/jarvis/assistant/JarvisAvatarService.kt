package com.jarvis.assistant

import android.app.Service
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import kotlin.math.max

class JarvisAvatarService : Service() {
    private lateinit var windowManager: WindowManager
    private var avatar: AvatarView? = null
    private var params: WindowManager.LayoutParams? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        showAvatar()
    }

    private fun showAvatar() {
        if (avatar != null) return
        val size = (64 * resources.displayMetrics.density).toInt()
        val view = AvatarView()
        val lp = WindowManager.LayoutParams(
            size,
            size,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            android.graphics.PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = (10 * resources.displayMetrics.density).toInt()
            y = (90 * resources.displayMetrics.density).toInt()
        }
        try {
            windowManager.addView(view, lp)
            avatar = view
            params = lp
        } catch (_: Exception) {
            stopSelf()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        avatar?.let { try { windowManager.removeView(it) } catch (_: Exception) { } }
        avatar = null
        super.onDestroy()
    }

    private inner class AvatarView : View(this@JarvisAvatarService) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val handler = Handler(Looper.getMainLooper())
        private var angle = 0f
        private var downX = 0f
        private var downY = 0f
        private var startX = 0
        private var startY = 0
        private var moved = false
        private val density = resources.displayMetrics.density

        init {
            setLayerType(View.LAYER_TYPE_SOFTWARE, null)
            handler.post(object : Runnable {
                override fun run() {
                    angle = (angle + 3f) % 360f
                    invalidate()
                    handler.postDelayed(this, 45)
                }
            })
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width / 2f
            val cy = height / 2f
            val radius = width * 0.34f

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.7f * density
            paint.color = Color.argb(190, 48, 205, 255)
            paint.setShadowLayer(9f * density, 0f, 0f, Color.rgb(0, 170, 255))
            canvas.drawCircle(cx, cy, radius + 5f * density, paint)
            paint.clearShadowLayer()

            canvas.save()
            canvas.rotate(angle, cx, cy)
            paint.color = Color.argb(210, 90, 225, 255)
            paint.strokeWidth = 2f * density
            canvas.drawArc(cx - radius - 8f * density, cy - radius - 8f * density,
                cx + radius + 8f * density, cy + radius + 8f * density, 205f, 105f, false, paint)
            paint.color = Color.argb(130, 30, 135, 220)
            canvas.drawArc(cx - radius - 8f * density, cy - radius - 8f * density,
                cx + radius + 8f * density, cy + radius + 8f * density, 25f, 75f, false, paint)
            canvas.restore()

            paint.style = Paint.Style.FILL
            paint.shader = RadialGradient(cx - radius * .25f, cy - radius * .3f,
                radius * 1.5f, intArrayOf(Color.rgb(120, 235, 255), Color.rgb(13, 74, 130), Color.rgb(3, 15, 36)),
                floatArrayOf(0f, .48f, 1f), Shader.TileMode.CLAMP)
            paint.setShadowLayer(10f * density, 0f, 0f, Color.rgb(0, 170, 255))
            canvas.drawCircle(cx, cy, radius, paint)
            paint.shader = null
            paint.clearShadowLayer()

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.2f * density
            paint.color = Color.argb(230, 115, 235, 255)
            canvas.drawCircle(cx, cy, radius, paint)

            paint.style = Paint.Style.FILL
            paint.color = Color.rgb(105, 245, 255)
            paint.setShadowLayer(7f * density, 0f, 0f, Color.CYAN)
            canvas.drawOval(cx - radius * .52f, cy - radius * .18f, cx - radius * .12f, cy + radius * .08f, paint)
            canvas.drawOval(cx + radius * .12f, cy - radius * .18f, cx + radius * .52f, cy + radius * .08f, paint)
            paint.clearShadowLayer()
            paint.color = Color.argb(210, 90, 230, 255)
            canvas.drawArc(cx - radius * .25f, cy + radius * .02f, cx + radius * .25f, cy + radius * .42f, 15f, 150f, false, paint)
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            val lp = params ?: return false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = lp.x
                    startY = lp.y
                    moved = false
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (kotlin.math.abs(dx) > 5f * density || kotlin.math.abs(dy) > 5f * density) moved = true
                    if (moved) {
                        lp.x = max(0, startX - dx.toInt())
                        lp.y = max(0, startY + dy.toInt())
                        try { windowManager.updateViewLayout(this, lp) } catch (_: Exception) { }
                    }
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        val open = Intent(this@JarvisAvatarService, MainActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        startActivity(open)
                    }
                    return true
                }
            }
            return true
        }
    }
}
