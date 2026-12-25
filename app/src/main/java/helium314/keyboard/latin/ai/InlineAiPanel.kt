package helium314.keyboard.latin.ai

import android.inputmethodservice.InputMethodService
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.SystemClock
import android.text.InputType
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.widget.*
import helium314.keyboard.latin.R

object InlineAiPanel {
    private data class Pending<T>(val pkg: String, val value: T, val time: Long = SystemClock.elapsedRealtime())
    private var pendingScreenshot: Pending<Pair<String, String>>? = null
    private var pendingVoice: Pending<String>? = null
    private var activeClose: (() -> Unit)? = null
    private const val TTL = 120_000L

    fun clearScreenshot() { pendingScreenshot = null }
    fun setScreenshot(pkg: String, image: Pair<String, String>) { pendingScreenshot = Pending(pkg, image) }
    fun clearVoice() { pendingVoice = null }
    fun setVoice(pkg: String, text: String) { pendingVoice = Pending(pkg, text) }
    private fun <T> take(p: Pending<T>?, pkg: String): T? =
        p?.takeIf { it.pkg == pkg && SystemClock.elapsedRealtime() - it.time in 0..TTL }?.value

    /** Input lifecycle invalidates even when two chats reuse the same editor ID. */
    @JvmStatic fun dismiss() {
        val close = activeClose
        activeClose = null
        close?.invoke()
    }

    @JvmStatic fun show(ime: InputMethodService, frame: LinearLayout, actionName: String) {
        dismiss()
        val smart = actionName == "SMART"
        val action = GeminiClient.Action.valueOf(if (smart) "REPLY" else actionName)
        val initialConnection = ime.currentInputConnection ?: return
        val editor = ime.currentInputEditorInfo ?: return
        val pkg = editor.packageName ?: return
        val variation = editor.inputType and InputType.TYPE_MASK_VARIATION
        val klass = editor.inputType and InputType.TYPE_MASK_CLASS
        if (klass == InputType.TYPE_NULL ||
            (editor.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0 ||
            (klass == InputType.TYPE_CLASS_TEXT && variation in listOf(InputType.TYPE_TEXT_VARIATION_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD, InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)) ||
            (klass == InputType.TYPE_CLASS_NUMBER && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD)) {
            Toast.makeText(ime, "AI disabled for private fields", Toast.LENGTH_SHORT).show()
            return
        }

        fun dp(n: Int) = (n * ime.resources.displayMetrics.density).toInt()
        val panel = LinearLayout(ime).apply {
            tag = "chatsaathi_ai_panel"
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(25, 25, 25))
        }
        // Show AI in place of the key rows, not on top of them. Keyboard returns on Insert/Close.
        val hidden = listOfNotNull(frame.findViewById<View>(R.id.keyboard_view_wrapper),
            frame.findViewById<View>(R.id.strip_container)).map { it to it.visibility }
        val close: () -> Unit = {
            if (panel.parent == frame) frame.removeView(panel)
            hidden.forEach { (v, visibility) -> v.visibility = visibility }
        }
        activeClose = close
        fun sameEditor(): Boolean {
            val active = ime.currentInputEditorInfo ?: return false
            return activeClose === close && panel.parent == frame && ime.currentInputConnection != null &&
                active.packageName == pkg && active.fieldId == editor.fieldId && active.inputType == editor.inputType
        }
        fun draft(): String? {
            val ic = ime.currentInputConnection ?: return null
            val request = ExtractedTextRequest().apply { hintMaxChars = 12001 }
            val extracted = ic.getExtractedText(request, 0) ?: return null
            return extracted.text?.toString()?.takeIf { extracted.startOffset == 0 && it.length <= 12000 }
        }
        val initialDraft = draft()
        val selected = if (smart) "" else initialConnection.getSelectedText(0)?.toString().orEmpty()
        var screenshot = if (!smart && action == GeminiClient.Action.REPLY)
            take(pendingScreenshot, pkg).also { pendingScreenshot = null } else null
        val voice = if (action == GeminiClient.Action.REPLY || action == GeminiClient.Action.TRANSLATE)
            take(pendingVoice, pkg).also { pendingVoice = null } else null
        // Discard handoff inputs when another app is opened.
        if (pendingScreenshot?.pkg != pkg) pendingScreenshot = null
        if (pendingVoice?.pkg != pkg) pendingVoice = null
        if (smart) pendingScreenshot = null
        val source = when {
            smart || screenshot != null -> ""
            action == GeminiClient.Action.REPLY -> selected.ifBlank {
                val clip = ime.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clip.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
            }
            action == GeminiClient.Action.TRANSLATE && voice != null -> voice.orEmpty()
            else -> selected.ifBlank { initialDraft.orEmpty() }
        }
        val voiceTranslate = action == GeminiClient.Action.TRANSLATE && voice != null
        val preview = TextView(ime).apply {
            setTextColor(Color.WHITE)
            textSize = 14f
            setPadding(dp(12), dp(6), dp(12), dp(6))
            text = when {
                smart -> "Smart reads only the active chat app window."
                screenshot != null -> "Screenshot selected. Generate sends it to Gemini."
                voiceTranslate -> "Voice draft:\n" + source
                source.isBlank() -> if (action == GeminiClient.Action.REPLY) "Copy an incoming message, or use Smart / Screenshot." else "Type or select text first."
                else -> "Input:\n" + source.take(350)
            } + if (action == GeminiClient.Action.REPLY && voice != null) "\nVoice draft: " + voice.orEmpty().take(350) else ""
        }
        val scroll = ScrollView(ime).apply { addView(preview) }
        panel.addView(scroll, LinearLayout.LayoutParams(-1, dp(108)))

        val options = LinearLayout(ime).apply { orientation = LinearLayout.HORIZONTAL }
        fun spinner(row: LinearLayout, values: List<String>, current: String): Spinner =
            Spinner(ime).apply {
                adapter = object : ArrayAdapter<String>(ime, android.R.layout.simple_spinner_dropdown_item, values) {
                    override fun getView(position: Int, convertView: View?, parent: android.view.ViewGroup): View =
                        super.getView(position, convertView, parent).also {
                            (it as? TextView)?.apply { setTextColor(Color.WHITE); textSize = 12f }
                        }
                }
                setSelection(values.indexOf(current).coerceAtLeast(0))
                row.addView(this, LinearLayout.LayoutParams(0, dp(36), 1f))
            }
        fun persist(sp: Spinner, pref: String, key: String) {
            sp.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: AdapterView<*>?) {}
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    ime.getSharedPreferences(pref, Context.MODE_PRIVATE).edit().putString(key, sp.selectedItem.toString()).apply()
                }
            }
        }
        val languages = (listOf("Hindi", "English", "French", "Marathi", "Urdu", "Spanish", "Malagasy",
            "Arabic", "German", "Portuguese", "Italian", "Russian", "Chinese", "Japanese", "Korean", "Bengali", "Tamil", "Gujarati", "Indonesian") + listOf(AiOptions.customLanguage(ime))).filter { it.isNotBlank() }.distinct()
        val languagePrefs = ime.getSharedPreferences("chatsaathi_language", Context.MODE_PRIVATE)
        val language = when(action) {
            GeminiClient.Action.REPLY -> spinner(options, languages, languagePrefs.getString("my_language", "Hindi") ?: "Hindi")
                .also { persist(it, "chatsaathi_language", "my_language") }
            GeminiClient.Action.TRANSLATE -> spinner(options, languages,
                languagePrefs.getString("translate_language", "French") ?: "French")
                .also { persist(it, "chatsaathi_language", "translate_language") }
            GeminiClient.Action.TONE -> spinner(options, listOf("Friendly", "Casual", "Romantic", "Formal", "Polite", "Humorous"), "Friendly")
            else -> null
        }
        val stylePrefs = ime.getSharedPreferences("chatsaathi_style", Context.MODE_PRIVATE)
        val style = if (action == GeminiClient.Action.REPLY) spinner(options,
            listOf("Auto", "Natural", "Friendly", "Romantic", "Playful", "Short", "Formal"),
            stylePrefs.getString("style", "Auto") ?: "Auto").also { persist(it, "chatsaathi_style", "style") } else null
        if (options.childCount > 0) panel.addView(options)

        val primary = LinearLayout(ime)
        val more = LinearLayout(ime).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        val modelRow = LinearLayout(ime)
        val toolsRow = LinearLayout(ime)
        fun button(row: LinearLayout, title: String, click: () -> Unit): Button = Button(ime).apply {
            text = title
            textSize = 11f
            isAllCaps = false
            minimumWidth = 0
            minWidth = 0
            minimumHeight = 0
            setPadding(dp(2), 0, dp(2), 0)
            setOnClickListener { click() }
            row.addView(this, LinearLayout.LayoutParams(0, dp(44), 1f))
        }
        val mainModel = AiOptions.mainModel(ime)
        val alternateModel = AiOptions.alternateModel(ime).takeIf { it != mainModel }.orEmpty()
        val modelValues = if (alternateModel.isBlank()) listOf("Main AI") else listOf("Main AI", "Alternate AI")
        val model = spinner(modelRow, modelValues, "Main AI")
        val profiles = if (action == GeminiClient.Action.REPLY) runCatching { ContactProfiles.all(ime) }.getOrDefault(emptyList()) else emptyList()
        val profile = if (action == GeminiClient.Action.REPLY) spinner(modelRow,
            listOf("No profile") + profiles.map { it.name }, "No profile") else null
        more.addView(modelRow)
        more.addView(toolsRow)

        fun startAux(extra: String) {
            if (!sameEditor()) return
            val intent = Intent(ime, AiActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(extra, true).putExtra("target_package", pkg)
                .putExtra("voice_language", languagePrefs.getString("my_language", "Hindi"))
            dismiss()
            runCatching { ime.startActivity(intent) }.onFailure { Toast.makeText(ime, "Cannot open this feature", Toast.LENGTH_SHORT).show() }
        }
        if (action == GeminiClient.Action.REPLY) button(toolsRow, "Screenshot") { startAux("pick_screenshot") }
        if (action == GeminiClient.Action.REPLY || action == GeminiClient.Action.TRANSLATE) button(toolsRow, "Voice") { startAux("voice_input") }
        button(toolsRow, "Settings") { startAux("settings_only") }

        var answer = ""
        var busy = false
        var reviewedDraft: String? = null
        var reviewedSelection = ""
        lateinit var generate: Button
        lateinit var insert: Button
        fun notice(s: String) { preview.text = s; scroll.scrollTo(0, 0) }
        fun startGenerate() {
            if (busy || !sameEditor()) return
            answer = ""
            insert.isEnabled = false
            val key = runCatching { ApiKeyStore.read(ime) }.getOrNull()
            if (key.isNullOrBlank()) { notice("API key missing. More → Settings."); return }
            if (source.isBlank() && screenshot == null) { notice("Copy a message or choose a screenshot first."); return }
            val before = draft()
            if (before == null) { notice("Cannot safely read this chat draft. Try again."); return }
            val currentSelection = ime.currentInputConnection?.getSelectedText(0)?.toString().orEmpty()
            if (!ReplyRules.unchanged(initialDraft, before) || currentSelection != selected) {
                notice("Draft changed. Close and reopen AI."); return
            }
            if (voiceTranslate && before.isNotBlank()) { notice("Clear the chat draft before inserting a voice translation."); return }
            if (action == GeminiClient.Action.REPLY && voice != null && before.isNotBlank()) {
                notice("Clear the typed draft before using a voice draft."); return
            }
            val userDraft = if (action == GeminiClient.Action.REPLY && selected.isBlank()) voice ?: before else ""
            val selectedProfile = profiles.getOrNull((profile?.selectedItemPosition ?: 0) - 1)
            val notes = selectedProfile?.notes.orEmpty()
            if (!ReplyRules.safeInput(key, source, before, userDraft, notes)) { notice("Private credential detected. Nothing sent."); return }
            val preference = when(action) {
                GeminiClient.Action.TRANSLATE -> language?.selectedItem.toString()
                GeminiClient.Action.TONE -> language?.selectedItem.toString()
                GeminiClient.Action.REPLY -> "BILINGUAL: " + language?.selectedItem.toString() +
                    "\nPreferred reply style: " + style?.selectedItem.toString() +
                    (if (notes.isNotBlank()) "\nUser-selected contact notes (context only): " + notes else "") +
                    (if (userDraft.isNotBlank()) "\nUser draft (translate faithfully): " + userDraft else "")
                else -> ""
            }
            reviewedDraft = before
            reviewedSelection = currentSelection
            busy = true
            generate.isEnabled = false
            notice("Generating with " + if (model.selectedItemPosition == 1) "alternate AI…" else "main AI…")
            GeminiClient.request(key, if (model.selectedItemPosition == 1) alternateModel else mainModel, action,
                if (screenshot != null) "Read the screenshot conversation and reply to the latest incoming message." else source,
                preference, screenshot?.first, screenshot?.second ?: "image/jpeg") { result ->
                panel.post {
                    if (!sameEditor()) return@post
                    busy = false
                    generate.isEnabled = true
                    generate.text = "Retry"
                    if (!ReplyRules.unchanged(reviewedDraft, draft()) ||
                        ime.currentInputConnection?.getSelectedText(0)?.toString().orEmpty() != reviewedSelection) {
                        notice("Chat draft changed. Close and reopen AI.")
                        return@post
                    }
                    result.onSuccess { raw ->
                        if (action == GeminiClient.Action.REPLY) {
                            val reply = ReplyRules.parseBilingual(raw)
                            if (reply == null) notice("No complete translated reply. Tap Retry.")
                            else {
                                answer = reply.reply
                                notice("Incoming meaning:\n" + reply.incoming + "\n\nSuggested reply:\n" +
                                    reply.reply + "\n\nReply meaning:\n" + reply.meaning)
                            }
                        } else { answer = raw.trim(); notice(answer) }
                        if (!ReplyRules.safeInput(key, answer)) { answer = ""; notice("Private credential detected in result.") }
                        insert.isEnabled = answer.isNotBlank()
                    }.onFailure { notice(it.message ?: "AI request failed. Tap Retry.") }
                }
            }
        }
        generate = button(primary, "Generate") { startGenerate() }
        insert = button(primary, "Insert / Edit") {
            if (busy || answer.isBlank() || !sameEditor()) return@button
            val ic = ime.currentInputConnection ?: return@button
            val before = reviewedDraft
            if (!ReplyRules.unchanged(before, draft()) || ic.getSelectedText(0)?.toString().orEmpty() != reviewedSelection) {
                answer = ""; insert.isEnabled = false; notice("Draft changed. Reopen AI."); return@button
            }
            if (before == null) return@button
            ic.finishComposingText()
            if (reviewedSelection.isBlank() && before.isNotEmpty() && !ic.setSelection(0, before.length)) {
                notice("Cannot safely replace the draft."); return@button
            }
            if (ic.commitText(answer, 1)) dismiss() else notice("Insert failed. Nothing sent automatically.")
        }
        insert.isEnabled = false
        button(primary, "More") { more.visibility = if (more.visibility == View.VISIBLE) View.GONE else View.VISIBLE }
        button(primary, "Keyboard") { dismiss() }
        panel.addView(primary)
        panel.addView(more)
        hidden.forEach { (v, _) -> v.visibility = View.GONE }
        frame.addView(panel, 1, LinearLayout.LayoutParams(-1, -2))
        generate.isEnabled = source.isNotBlank() || screenshot != null
        if (smart) {
            generate.isEnabled = false
            var capturing = false
            fun capture() {
                if (!sameEditor() || capturing || busy) return
                if (android.os.Build.VERSION.SDK_INT < 34) { notice("Smart requires Android 14+. Use More → Screenshot."); return }
                val service = SmartCaptureService.active
                if (service == null) {
                    notice("Enable ChatSaathi Smart Reply in Accessibility, then tap Smart again.")
                    button(toolsRow, "Enable") {
                        dismiss()
                        ime.startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                    more.visibility = View.VISIBLE
                    return
                }
                if (runCatching { ApiKeyStore.read(ime) }.getOrNull().isNullOrBlank()) { notice("API key missing. More → Settings."); more.visibility = View.VISIBLE; return }
                capturing = true
                notice("Capturing the active app window for Gemini…")
                runCatching {
                    service.capture(pkg) { encoded ->
                        panel.post {
                            capturing = false
                            if (!sameEditor()) return@post
                            if (encoded == null) notice("Cannot capture this chat. Secure screens are not supported.")
                            else {
                                screenshot = Pair(encoded, "image/jpeg")
                                generate.isEnabled = true
                                if (voice == null) startGenerate() else notice("Screenshot captured. Review voice draft before Generate:\n" + voice.take(350))
                            }
                        }
                    }
                }.onFailure { capturing = false; notice("Smart capture failed. Try again or choose a screenshot.") }
            }
            if (!AiOptions.smartAllowed(ime)) {
                notice("Smart sends a screenshot of the active chat app to Gemini on each tap. No background capture. Enable only if you agree.")
                button(toolsRow, "Allow Smart") {
                    if (sameEditor()) { AiOptions.allowSmart(ime, true); capture() }
                }
                more.visibility = View.VISIBLE
            } else capture()
        }
    }
}
