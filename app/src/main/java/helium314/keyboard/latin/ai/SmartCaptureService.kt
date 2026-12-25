package helium314.keyboard.latin.ai

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.os.Build
import android.view.Display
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
    override fun onDestroy() { if (active === this) active = null; super.onDestroy() }
    fun capture(callback: (String?) -> Unit) {
        if (Build.VERSION.SDK_INT < 30) { callback(null); return }
        takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
            override fun onFailure(errorCode: Int) { callback(null) }
            override fun onSuccess(result: ScreenshotResult) {
                val encoded = runCatching {
                    val buffer = result.hardwareBuffer
                    try {
                        val bitmap = Bitmap.wrapHardwareBuffer(buffer, result.colorSpace) ?: error("No bitmap")
                        val copy = bitmap.copy(Bitmap.Config.ARGB_8888, false) ?: error("No copy")
                        try {
                            val out = ByteArrayOutputStream()
                            copy.compress(Bitmap.CompressFormat.JPEG, 80, out)
                            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                        } finally { copy.recycle(); bitmap.recycle() }
                    } finally { buffer.close() }
                }.getOrNull()
                callback(encoded)
            }
        })
    }
}
