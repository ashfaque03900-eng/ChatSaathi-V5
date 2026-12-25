package helium314.keyboard.latin.ai

import android.app.Activity
import android.os.Bundle
import android.widget.*
import android.text.InputType
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color

class AiActivity : Activity() {
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 901) return
        if (resultCode == RESULT_OK) {
            val uri = data?.data
            if (uri != null) runCatching {
                val mime = contentResolver.getType(uri) ?: "image/jpeg"
                require(mime in listOf("image/jpeg", "image/png", "image/webp"))
                val bytes = contentResolver.openInputStream(uri)!!.use { stream ->
                    val out = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    while (true) {
                        val count = stream.read(buffer)
                        if (count < 0) break
                        require(out.size() + count <= 6_000_000)
                        out.write(buffer, 0, count)
                    }
                    out.toByteArray()
                }
                InlineAiPanel.pendingScreenshot = Pair(android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP), mime)
            }.onFailure { Toast.makeText(this, "Cannot read screenshot (maximum 6 MB)", Toast.LENGTH_LONG).show() }
        }
        finish()
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent.getBooleanExtra("pick_screenshot", false)) {
            InlineAiPanel.pendingScreenshot = null
            if (savedInstanceState == null) {
                val picker = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
                    type = "image/*"
                    addCategory(android.content.Intent.CATEGORY_OPENABLE)
                }
                runCatching { startActivityForResult(picker, 901) }.onFailure { finish() }
            }
            return
        }
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 24)
            setBackgroundColor(Color.BLACK)
        }
        val scroll = ScrollView(this).apply { addView(layout) }
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK
        scroll.setBackgroundColor(Color.BLACK)
        scroll.setOnApplyWindowInsetsListener { view, insets ->
            @Suppress("DEPRECATION")
            view.setPadding(0, insets.systemWindowInsetTop, 0, insets.systemWindowInsetBottom)
            insets
        }
        setContentView(scroll)
        fun label(value: String) = TextView(this).apply {
            text = value
            setTextColor(Color.WHITE)
            layout.addView(this)
        }
        fun field(hintText: String) = EditText(this).apply {
            hint = hintText
            setTextColor(Color.WHITE)
            setHintTextColor(Color.LTGRAY)
            layout.addView(this)
        }
        fun button(title: String, action: () -> Unit) = Button(this).apply {
            text = title
            setOnClickListener { action() }
            layout.addView(this)
        }
        label("ChatSaathi AI — " + (intent.getStringExtra("action") ?: "REPLY"))
        label("Only text you submit is sent to Gemini. Google API charges and policies may apply.")
        val settingsOnly = intent.getBooleanExtra("settings_only", false)
        val settings = button("API settings") {}
        val key = field("Gemini API key")
        key.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        val status = label("")
        val save = button("Save API key") {
            runCatching { ApiKeyStore.save(this, key.text.toString()) }
                .onSuccess { key.text.clear(); status.text = "Key saved"; if (settingsOnly) finish() }
                .onFailure { status.text = "Could not save key" }
        }
        val remove = button("Remove API key") {
            runCatching { ApiKeyStore.clear(this) }
                .onSuccess { status.text = "Key removed" }
                .onFailure { status.text = "Could not remove key" }
        }
        val model = field("Gemini model ID").apply { setText("gemini-3-flash-preview") }
        val settingsViews = listOf(key, save, remove, model)
        fun showSettings(show: Boolean) { settingsViews.forEach { it.visibility = if (show) android.view.View.VISIBLE else android.view.View.GONE } }
        showSettings(settingsOnly || runCatching { ApiKeyStore.read(this).isNullOrBlank() }.getOrDefault(true))
        settings.setOnClickListener { showSettings(key.visibility != android.view.View.VISIBLE) }
        if (settingsOnly) {
            button("Back to chat") { finish() }
            return
        }
        val source = field("Paste or type message")
        source.setText(intent.getStringExtra("source").orEmpty())
        val preference = field(when (intent.getStringExtra("action")) { "TRANSLATE" -> "Target language"; "TONE" -> "Desired tone"; else -> "Additional instructions (optional)" })
        val output = field("AI reply preview")
        val actions = mutableListOf<Button>()
        val preferred = intent.getStringExtra("action")
        for (action in GeminiClient.Action.entries.sortedBy { if (it.name == preferred) 0 else 1 }) {
            actions += button(if (action.name == preferred) "${action.name} (selected)" else action.name) {
                val credential = runCatching { ApiKeyStore.read(this) }.getOrNull()
                if (credential.isNullOrBlank()) {
                    status.text = "Save your API key first"
                } else {
                    actions.forEach { it.isEnabled = false }
                    status.text = "Generating..."
                    GeminiClient.request(credential, model.text.toString().trim(), action,
                        source.text.toString(), preference.text.toString()) { result ->
                        runOnUiThread {
                            if (!isFinishing && !isDestroyed) {
                                actions.forEach { it.isEnabled = true }
                                result.onSuccess { output.setText(it); status.text = "Review your draft" }
                                    .onFailure { status.text = it.message ?: "Request failed" }
                            }
                        }
                    }
                }
            }
        }
        button("Copy reviewed reply") {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("ChatSaathi reply", output.text.toString()))
            status.text = "Copied"
            finish()
        }
    }
}
