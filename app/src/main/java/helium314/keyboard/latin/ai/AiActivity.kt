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
        val target = intent.getStringExtra("target_package").orEmpty()
        if (requestCode == 902) {
            if (resultCode == RESULT_OK && target.isNotBlank()) {
                val spoken = data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.trim()
                if (!spoken.isNullOrBlank() && spoken.length <= 12000) {
                    InlineAiPanel.setVoice(target, spoken)
                    Toast.makeText(this, "Voice ready. Return to the same chat and tap AI Reply or Translate.", Toast.LENGTH_LONG).show()
                }
            }
            finish()
            return
        }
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
                require(target.isNotBlank())
                InlineAiPanel.setScreenshot(target, Pair(android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP), mime))
                Toast.makeText(this, "Return to the same chat and tap AI Reply.", Toast.LENGTH_LONG).show()
            }.onFailure { Toast.makeText(this, "Cannot read screenshot (maximum 6 MB)", Toast.LENGTH_LONG).show() }
        }
        finish()
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        if (intent.getBooleanExtra("voice_input", false)) {
            if (savedInstanceState == null) {
                InlineAiPanel.clearVoice()
                val recognition = android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    val lang = when (intent.getStringExtra("voice_language")) {
                        "Hindi" -> "hi-IN"; "Marathi" -> "mr-IN"; "French" -> "fr-FR"; "Urdu" -> "ur-IN"
                        "English" -> "en-IN"; "Gujarati" -> "gu-IN"; "Bengali" -> "bn-IN"; "Tamil" -> "ta-IN"
                        else -> java.util.Locale.getDefault().toLanguageTag()
                    }
                    putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, lang)
                    putExtra(android.speech.RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                    putExtra(android.speech.RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                    putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "Speak your draft. Device speech service may use internet.")
                }
                runCatching { startActivityForResult(recognition, 902) }.onFailure {
                    Toast.makeText(this, "No speech recognition app available", Toast.LENGTH_LONG).show()
                    finish()
                }
            }
            return
        }
        if (intent.getBooleanExtra("pick_screenshot", false)) {
            InlineAiPanel.clearScreenshot()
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
            imeOptions = imeOptions or android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            layout.addView(this)
        }
        fun button(title: String, action: () -> Unit) = Button(this).apply {
            text = title
            setOnClickListener { action() }
            layout.addView(this)
        }
        label("ChatSaathi AI — " + (intent.getStringExtra("action") ?: "REPLY"))
        label("Only text, selected contact notes and screenshots you submit are sent to Gemini. Google API charges and policies may apply. Nothing is sent to your chat automatically.")
        val settingsOnly = intent.getBooleanExtra("settings_only", false)
        val settings = button("API settings") {}
        val key = field("Gemini API key")
        key.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        val status = label("")
        val save = button("Save API key") {
            runCatching { ApiKeyStore.save(this, key.text.toString()) }
                .onSuccess { key.text.clear(); status.text = "Key saved" }
                .onFailure { status.text = "Could not save key" }
        }
        val remove = button("Remove API key") {
            runCatching { ApiKeyStore.clear(this) }
                .onSuccess { status.text = "Key removed" }
                .onFailure { status.text = "Could not remove key" }
        }
        val model = field("Main Gemini model ID").apply { setText(AiOptions.mainModel(this@AiActivity)) }
        val alternate = field("Alternate Gemini model ID (optional)").apply { setText(AiOptions.alternateModel(this@AiActivity)) }
        val saveModels = button("Save AI models") {
            runCatching { AiOptions.saveModels(this, model.text.toString().trim(), alternate.text.toString().trim()) }
                .onSuccess { status.text = "Models saved. Choose Main or Alternate in More." }
                .onFailure { status.text = "Enter valid model IDs (letters, numbers, hyphens, dots or underscores)." }
        }
        val custom = field("Additional translation language (optional)").apply { setText(AiOptions.customLanguage(this@AiActivity)) }
        val saveLanguage = button("Save translation language") {
            runCatching { AiOptions.saveCustomLanguage(this, custom.text.toString().trim()) }
                .onSuccess { status.text = "Language saved." }
                .onFailure { status.text = "Language name must be 40 characters or fewer." }
        }
        val smart = CheckBox(this).apply {
            text = "Allow one-tap Smart screenshot to Gemini"
            setTextColor(Color.WHITE)
            isChecked = AiOptions.smartAllowed(this@AiActivity)
            setOnCheckedChangeListener { _, checked -> AiOptions.allowSmart(this@AiActivity, checked) }
            layout.addView(this)
        }
        val settingsViews = listOf(key, save, remove, model, alternate, saveModels, custom, saveLanguage, smart)
        fun showSettings(show: Boolean) { settingsViews.forEach { it.visibility = if (show) android.view.View.VISIBLE else android.view.View.GONE } }
        showSettings(settingsOnly || runCatching { ApiKeyStore.read(this).isNullOrBlank() }.getOrDefault(true))
        settings.setOnClickListener { showSettings(key.visibility != android.view.View.VISIBLE) }
        if (settingsOnly) {
            label("Contact profiles — optional, encrypted on this device. Select a profile separately in each chat under More. Only its notes are sent when you Generate. Nothing is learned from chats automatically.")
            val slot = Spinner(this).apply {
                adapter = ArrayAdapter(this@AiActivity, android.R.layout.simple_spinner_dropdown_item, (1..ContactProfiles.SLOTS).map { "Contact slot $it" })
                layout.addView(this)
            }
            val name = field("Contact nickname (max 40 characters)")
            val notes = field("Optional notes / preferred style (max 800 characters)")
            notes.minLines = 2
            val profileStatus = label("")
            fun loadProfile() {
                runCatching { ContactProfiles.read(this, slot.selectedItemPosition + 1) }
                    .onSuccess { p ->
                        name.setText(p?.name.orEmpty())
                        notes.setText(p?.notes.orEmpty())
                        profileStatus.text = if (p == null) "Empty slot" else "Profile loaded"
                    }
                    .onFailure { name.text.clear(); notes.text.clear(); profileStatus.text = "Profile unavailable. Delete and create again if needed." }
            }
            slot.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: AdapterView<*>?) {}
                override fun onItemSelected(parent: AdapterView<*>?, view: android.view.View?, position: Int, id: Long) { loadProfile() }
            }
            button("Save contact profile") {
                val nick = name.text.toString().trim()
                val note = notes.text.toString().trim()
                val savedKey = runCatching { ApiKeyStore.read(this) }.getOrNull()
                if (!savedKey.isNullOrBlank() && !ReplyRules.safeInput(savedKey, nick, note)) {
                    profileStatus.text = "Do not store API credentials in profile notes."
                } else runCatching { ContactProfiles.save(this, slot.selectedItemPosition + 1, nick, note) }
                    .onSuccess { profileStatus.text = "Profile saved" }
                    .onFailure { profileStatus.text = "Save failed. Check nickname / notes limits." }
            }
            button("Delete selected profile") {
                runCatching { ContactProfiles.remove(this, slot.selectedItemPosition + 1) }
                    .onSuccess { loadProfile() }.onFailure { profileStatus.text = "Could not delete profile." }
            }
            label("Voice input uses your phone's speech recognition service, which may use internet. Review the transcript before generating.")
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
