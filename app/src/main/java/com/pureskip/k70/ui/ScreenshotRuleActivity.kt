package com.pureskip.k70.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.os.Bundle
import android.view.MotionEvent
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatImageView
import com.pureskip.k70.databinding.ActivityScreenshotRuleBinding
import com.pureskip.k70.engine.UserAdRule
import com.pureskip.k70.engine.UserRuleStore
import com.pureskip.k70.service.AdSkipAccessibilityService
import java.util.UUID

class ScreenshotRuleActivity : AppCompatActivity() {

    private lateinit var binding: ActivityScreenshotRuleBinding
    private lateinit var pickView: TouchPickImageView

    private var selectedRx: Float = -1f
    private var selectedRy: Float = -1f

    private val imagePickerLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            loadBitmap(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityScreenshotRuleBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val lastPkg = AdSkipAccessibilityService.lastNonSystemPackage
        if (lastPkg.isNotBlank()) {
            binding.etPackageName.setText(lastPkg)
        }

        pickView = TouchPickImageView(this) { rx, ry ->
            selectedRx = rx
            selectedRy = ry
            binding.tvSelectedCoord.text = "已选点：X=${(rx * 100).toInt()}%, Y=${(ry * 100).toInt()}%"
        }
        binding.previewContainer.addView(pickView)

        binding.btnPickScreenshot.setOnClickListener {
            imagePickerLauncher.launch("image/*")
        }

        binding.btnSaveCoordRule.setOnClickListener {
            val pkg = binding.etPackageName.text.toString().trim()
            if (pkg.isEmpty() || !pkg.contains(".")) {
                Toast.makeText(this, "请输入正确的应用包名", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (selectedRx !in 0f..1f || selectedRy !in 0f..1f) {
                Toast.makeText(this, "请先在截屏图片上点选“跳过/关闭”位置", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val rule = UserAdRule(
                id = UUID.randomUUID().toString(),
                packageName = pkg,
                rx = selectedRx,
                ry = selectedRy
            )
            UserRuleStore.addRule(this, rule)
            Toast.makeText(this, "已保存纯坐标兜底规则", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    private fun loadBitmap(uri: Uri) {
        try {
            val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
            val bmp: Bitmap? = contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            }
            if (bmp != null) {
                pickView.setImageBitmap(bmp)
                selectedRx = -1f
                selectedRy = -1f
                binding.tvSelectedCoord.text = "请在图上点一下“跳过/×”的位置"
            }
        } catch (_: Exception) {
            Toast.makeText(this, "读取图片失败", Toast.LENGTH_SHORT).show()
        }
    }

    private class TouchPickImageView(
        context: Context,
        private val onPicked: (rx: Float, ry: Float) -> Unit
    ) : AppCompatImageView(context) {

        private var markerRx = -1f
        private var markerRy = -1f
        private val markerPaint = Paint().apply {
            color = Color.parseColor("#FFFF3B30")
            style = Paint.Style.STROKE
            strokeWidth = 6f
            isAntiAlias = true
        }
        private val centerPaint = Paint().apply {
            color = Color.parseColor("#FFFF3B30")
            style = Paint.Style.FILL
            isAntiAlias = true
        }

        init {
            scaleType = ScaleType.FIT_CENTER
        }

        private fun getBitmapRect(): RectF? {
            val d = drawable ?: return null
            val rect = RectF(0f, 0f, d.intrinsicWidth.toFloat(), d.intrinsicHeight.toFloat())
            val matrix = Matrix(imageMatrix)
            matrix.mapRect(rect)
            return rect
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (event.action == MotionEvent.ACTION_UP) {
                val rect = getBitmapRect() ?: return false
                if (rect.width() <= 0f || rect.height() <= 0f) return false
                if (!rect.contains(event.x, event.y)) return false

                markerRx = ((event.x - rect.left) / rect.width()).coerceIn(0f, 1f)
                markerRy = ((event.y - rect.top) / rect.height()).coerceIn(0f, 1f)
                invalidate()
                onPicked(markerRx, markerRy)
                return true
            }
            return true
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            if (markerRx in 0f..1f && markerRy in 0f..1f) {
                val rect = getBitmapRect() ?: return
                val cx = rect.left + markerRx * rect.width()
                val cy = rect.top + markerRy * rect.height()
                canvas.drawCircle(cx, cy, 28f, markerPaint)
                canvas.drawCircle(cx, cy, 8f, centerPaint)
            }
        }
    }
}
