package cn.nfctoolbox.presentation

import android.content.pm.ActivityInfo
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import com.journeyapps.barcodescanner.CaptureManager
import com.journeyapps.barcodescanner.DecoratedBarcodeView
import com.journeyapps.barcodescanner.ViewfinderView

/**
 * 支付宝收钱码专属相机扫码器：
 * - 默认强制以舒适自然的【竖屏 (Portrait)】启动，彻底解决 ZXing 原生 CaptureActivity 默认横屏扭脖子的问题；
 * - 顶部内建【切换横屏 / 切换竖屏】与【手电筒补光】悬浮胶囊按钮，遇到横置桌牌时可一键切换方向！
 */
class PortraitToggleCaptureActivity : ComponentActivity(), DecoratedBarcodeView.TorchListener {

    private lateinit var capture: CaptureManager
    private lateinit var barcodeScannerView: DecoratedBarcodeView
    private var isPortraitMode: Boolean = true
    private var isTorchOn: Boolean = false
    private lateinit var orientationBtn: TextView
    private lateinit var torchBtn: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        isPortraitMode = savedInstanceState?.getBoolean(KEY_PORTRAIT, true) ?: true
        requestedOrientation = if (isPortraitMode) {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        } else {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }

        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        barcodeScannerView = DecoratedBarcodeView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            setTorchListener(this@PortraitToggleCaptureActivity)
        }
        root.addView(barcodeScannerView)

        val topOverlay = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            val padH = dp(16)
            val padTop = dp(44)
            setPadding(padH, padTop, padH, dp(12))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP
            )
        }

        val closeBtn = createPillButton("✕ 返回") {
            finish()
        }
        topOverlay.addView(closeBtn)

        val spacer = android.view.View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        }
        topOverlay.addView(spacer)

        torchBtn = createPillButton("🔦 补光灯") {
            if (isTorchOn) {
                barcodeScannerView.setTorchOff()
            } else {
                barcodeScannerView.setTorchOn()
            }
        }
        val torchLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { marginEnd = dp(10) }
        topOverlay.addView(torchBtn, torchLp)

        orientationBtn = createPillButton(if (isPortraitMode) "⇄ 切换横屏" else "⇅ 切回竖屏") {
            isPortraitMode = !isPortraitMode
            requestedOrientation = if (isPortraitMode) {
                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            } else {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }
            orientationBtn.text = if (isPortraitMode) "⇄ 切换横屏" else "⇅ 切回竖屏"
        }
        topOverlay.addView(orientationBtn)

        root.addView(topOverlay)
        setContentView(root)

        capture = CaptureManager(this, barcodeScannerView)
        capture.initializeFromIntent(intent, savedInstanceState)
        capture.decode()
    }

    private fun createPillButton(label: String, onClick: () -> Unit): TextView {
        val bg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(20).toFloat()
            setColor(0xAA14181F.toInt())
            setStroke(dp(1), 0x55FFFFFF)
        }
        return TextView(this).apply {
            text = label
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            background = bg
            setPadding(dp(14), dp(8), dp(14), dp(8))
            setOnClickListener { onClick() }
        }
    }

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    override fun onTorchOn() {
        isTorchOn = true
        torchBtn.text = "🔦 关闭补光"
    }

    override fun onTorchOff() {
        isTorchOn = false
        torchBtn.text = "🔦 补光灯"
    }

    override fun onResume() {
        super.onResume()
        capture.onResume()
    }

    override fun onPause() {
        super.onPause()
        capture.onPause()
    }

    override fun onDestroy() {
        super.onDestroy()
        capture.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_PORTRAIT, isPortraitMode)
        capture.onSaveInstanceState(outState)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        return barcodeScannerView.onKeyDown(keyCode, event) || super.onKeyDown(keyCode, event)
    }

    companion object {
        private const val KEY_PORTRAIT = "scanner_is_portrait"
    }
}
