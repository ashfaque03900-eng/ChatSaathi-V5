package helium314.keyboard.latin.ai

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.os.Build
import android.view.accessibility.AccessibilityEvent
import android.util.Base64
import java.io.ByteArrayOutputStream

class SmartCaptureService : AccessibilityService() {
    companion object {
        @Volatile var active: SmartCaptureService? = null
            private set
    }
    override fun onServiceConnected() { active = this }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}
    override fun onDestroy() { if (active === this) active = null; imageExecutor.shutdown(); super.onDestroy() }
    private val imageExecutor = java.util.concurrent.Executors.newSingleThreadExecutor()
    fun capture(packageName: String, callback: (String?) -> Unit) {
        if (Build.VERSION.SDK_INT < 34 || !AiOptions.smartAllowed(this) || packageName == this.packageName) { callback(null); return }
        val target = windows.filter { it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION && (it.isFocused || it.isActive) }
            .filter { window -> window.root?.let { root -> try { root.packageName?.toString() == packageName } finally { root.recycle() } } == true }
            .sortedByDescending { it.isFocused || it.isActive }.firstOrNull()
        if (target == null) { callback(null); return }
        takeScreenshotOfWindow(target.id, imageExecutor, object : TakeScreenshotCallback {
            override fun onFailure(errorCode: Int) { mainExecutor.execute { callback(null) } }
            override fun onSuccess(result: ScreenshotResult) {
                val encoded = runCatching {
                    val buffer = result.hardwareBuffer
                    try {
                        val bitmap = Bitmap.wrapHardwareBuffer(buffer, result.colorSpace) ?: error("No bitmap")
                        val copy = bitmap.copy(Bitmap.Config.ARGB_8888, false) ?: error("No copy")
                        try {
                            val scale = minOf(1f, 1600f / maxOf(copy.width, copy.height))
                            val resized = if (scale < 1f) Bitmap.createScaledBitmap(copy, (copy.width * scale).toInt().coerceAtLeast(1), (copy.height * scale).toInt().coerceAtLeast(1), true) else copy
                            try {
                                val out = ByteArrayOutputStream()
                                resized.compress(Bitmap.CompressFormat.JPEG, 82, out)
                                Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                            } finally { if (resized !== copy) resized.recycle() }
                        } finally { copy.recycle(); bitmap.recycle() }
                    } finally { buffer.close() }
                }.getOrNull()
                mainExecutor.execute { callback(encoded) }
            }
        })
    }
}
