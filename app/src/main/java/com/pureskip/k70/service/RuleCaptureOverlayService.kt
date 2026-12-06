package com.pureskip.k70.service

import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Toast
import com.pureskip.k70.engine.CapturedNodeInfo
import com.pureskip.k70.engine.UserAdRule
import com.pureskip.k70.engine.UserRuleStore
import java.util.UUID

/**
 * 悬浮采集球服务：用户手动开启后，可在广告页一键框出所有按钮并点击生成本地规则。
 */
class RuleCaptureOverlayService : Service() {

    private lateinit var windowManager: WindowManager
    private var floatingView: View? = null
    private var selectorView: View? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        showFloatingPill()
    }

    override fun onDestroy() {
        removeSelectorView()
        floatingView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {
            }
        }
        floatingView = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    @SuppressLint("ClickableViewAccessibility")
    private fun showFloatingPill() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#E61B6EF3"))
            setPadding(24, 14, 16, 14)
        }

        val btnCapture = Button(this).apply {
            text = "采集广告按钮"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.TRANSPARENT)
            setPadding(8, 0, 16, 0)
            setOnClickListener { triggerCapture() }
        }

        val btnClose = Button(this).apply {
            text = "关闭"
            setTextColor(Color.parseColor("#FFD6D6"))
            setBackgroundColor(Color.TRANSPARENT)
            setPadding(8, 0, 8, 0)
            setOnClickListener { stopSelf() }
        }

        container.addView(btnCapture)
        container.addView(btnClose)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 40
            y = 260
        }

        var initX = 0
        var initY = 0
        var touchX = 0f
        var touchY = 0f
        container.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initX = params.x
                    initY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = initX + (event.rawX - touchX).toInt()
                    params.y = initY + (event.rawY - touchY).toInt()
                    windowManager.updateViewLayout(container, params)
                    true
                }
                else -> false
            }
        }

        floatingView = container
        windowManager.addView(container, params)
    }

    private fun triggerCapture() {
        val service = AdSkipAccessibilityService.instance
        if (service == null) {
            Toast.makeText(this, "请先在主界面开启无障碍服务", Toast.LENGTH_SHORT).show()
            return
        }
        val nodes = service.captureVisibleNodes()
        if (nodes.isEmpty()) {
            Toast.makeText(this, "当前界面未抓取到控件，请使用“截屏选点兜底”", Toast.LENGTH_LONG).show()
            return
        }
        showNodeSelector(nodes)
    }

    private fun showNodeSelector(nodes: List<CapturedNodeInfo>) {
        removeSelectorView()

        val overlay = object : View(this) {
            private val boxPaint = Paint().apply {
                color = Color.parseColor("#FFFF3B30")
                style = Paint.Style.STROKE
                strokeWidth = 4f
            }
            private val fillPaint = Paint().apply {
                color = Color.parseColor("#22FF3B30")
                style = Paint.Style.FILL
            }
            private val bannerPaint = Paint().apply {
                color = Color.parseColor("#CC000000")
                style = Paint.Style.FILL
            }
            private val textPaint = Paint().apply {
                color = Color.WHITE
                textSize = 38f
                isAntiAlias = true
            }

            override fun onDraw(canvas: Canvas) {
                super.onDraw(canvas)
                for (n in nodes) {
                    canvas.drawRect(n.bounds, fillPaint)
                    canvas.drawRect(n.bounds, boxPaint)
                }
                canvas.drawRect(0f, 80f, width.toFloat(), 170f, bannerPaint)
                canvas.drawText("请点击红框中的“跳过/关闭”按钮（点空白处取消）", 40f, 138f, textPaint)
            }

            @SuppressLint("ClickableViewAccessibility")
            override fun onTouchEvent(event: MotionEvent): Boolean {
                if (event.action == MotionEvent.ACTION_UP) {
                    val x = event.rawX.toInt()
                    val y = event.rawY.toInt()
                    val picked = nodes
                        .filter { it.bounds.contains(x, y) }
                        .minByOrNull { it.bounds.width().toLong() * it.bounds.height().toLong() }

                    removeSelectorView()
                    if (picked != null) {
                        savePickedNode(picked)
                    } else {
                        Toast.makeText(context, "已取消本次采集", Toast.LENGTH_SHORT).show()
                    }
                    return true
                }
                return true
            }
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        selectorView = overlay
        windowManager.addView(overlay, params)
    }

    private fun savePickedNode(node: CapturedNodeInfo) {
        val rx = node.bounds.centerX().toFloat() / node.screenWidth.coerceAtLeast(1)
        val ry = node.bounds.centerY().toFloat() / node.screenHeight.coerceAtLeast(1)
        val rule = UserAdRule(
            id = UUID.randomUUID().toString(),
            packageName = node.packageName,
            viewIdTail = node.viewIdTail,
            text = if (node.viewIdTail.isBlank()) node.text else "",
            contentDesc = if (node.viewIdTail.isBlank() && node.text.isBlank()) node.contentDesc else "",
            rx = rx,
            ry = ry
        )
        UserRuleStore.addRule(this, rule)
        Toast.makeText(this, "已保存本地规则：${rule.describe()}", Toast.LENGTH_LONG).show()
    }

    private fun removeSelectorView() {
        selectorView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {
            }
        }
        selectorView = null
    }

    companion object {
        fun start(context: Context) {
            context.startService(Intent(context, RuleCaptureOverlayService::class.java))
        }
    }
}
