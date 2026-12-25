package helium314.keyboard.latin.ai

import android.inputmethodservice.InputMethodService
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.widget.*
import android.view.View
import android.text.InputType

object InlineAiPanel {
    var pendingScreenshot: Pair<String, String>? = null
    @JvmStatic fun show(ime: InputMethodService, frame: LinearLayout, actionName: String) {
        frame.findViewWithTag<View>("chatsaathi_ai_panel")?.let { frame.removeView(it) }
        val smart = actionName == "SMART"
        val action = GeminiClient.Action.valueOf(if (smart) "REPLY" else actionName)
        val connection = ime.currentInputConnection ?: return
        val editor = ime.currentInputEditorInfo ?: return
        fun sameEditor(): Boolean {
            val active = ime.currentInputEditorInfo ?: return false
            return active.packageName == editor.packageName && active.fieldId == editor.fieldId && active.inputType == editor.inputType && ime.currentInputConnection != null
        }
        val variation = editor.inputType and InputType.TYPE_MASK_VARIATION
        if ((editor.imeOptions and android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0 || variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
            (editor.inputType and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_NUMBER &&
             variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD)) return
        val panel = LinearLayout(ime).apply {
            tag = "chatsaathi_ai_panel"
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(25,25,25))
        }
        val selected = if (smart) "" else connection.getSelectedText(0)?.toString().orEmpty()
        var source = if (smart) "" else if (action == GeminiClient.Action.REPLY) {
            selected.ifBlank {
                val clip = ime.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clip.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
            }
        } else selected.ifBlank { connection.getExtractedText(android.view.inputmethod.ExtractedTextRequest(), 0)?.text?.toString().orEmpty() }
        var screenshot = if (!smart && action == GeminiClient.Action.REPLY) pendingScreenshot.also { pendingScreenshot = null } else null
        val preview = TextView(ime).apply {
            setTextColor(Color.WHITE)
            text = if (screenshot != null) "Screenshot selected. Generate sends it to Gemini." else if (source.isBlank()) "Copy a message or select text first." else source.take(180)
            maxLines = 3
        }
        val scroll = ScrollView(ime).apply {
            isFillViewport = false
            addView(preview)
        }
        preview.setPadding(12, 8, 12, 8)
        panel.addView(scroll, LinearLayout.LayoutParams(-1, (100 * ime.resources.displayMetrics.density).toInt()))
        val choices = when (action) {
            GeminiClient.Action.REPLY, GeminiClient.Action.TRANSLATE -> listOf("English", "Hindi", "French", "Marathi", "Urdu", "Spanish", "Malagasy", "Arabic", "German")
            GeminiClient.Action.TONE -> listOf("Friendly", "Casual", "Romantic", "Formal", "Polite", "Humorous")
            else -> emptyList()
        }
        val selector = Spinner(ime)
        if (choices.isNotEmpty()) {
            selector.adapter = object : ArrayAdapter<String>(ime, android.R.layout.simple_spinner_dropdown_item, choices) {
                override fun getView(position: Int, convertView: View?, parent: android.view.ViewGroup): View = super.getView(position, convertView, parent).also { (it as? TextView)?.setTextColor(Color.WHITE) }
            }
            if (action == GeminiClient.Action.REPLY) {
                val prefs = ime.getSharedPreferences("chatsaathi_language", Context.MODE_PRIVATE)
                selector.setSelection(choices.indexOf(prefs.getString("my_language", "Hindi")).coerceAtLeast(0))
                selector.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                    override fun onNothingSelected(parent: AdapterView<*>?) {}
                    override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                        prefs.edit().putString("my_language", choices[position]).apply()
                    }
                }
            }
            panel.addView(selector)
        }
        val style = Spinner(ime)
        if (action == GeminiClient.Action.REPLY) {
            val styles = listOf("Auto", "Natural", "Friendly", "Romantic", "Playful", "Short", "Formal")
            style.adapter = object : ArrayAdapter<String>(ime, android.R.layout.simple_spinner_dropdown_item, styles) {
                override fun getView(position: Int, convertView: View?, parent: android.view.ViewGroup): View = super.getView(position, convertView, parent).also { (it as? TextView)?.setTextColor(Color.WHITE) }
            }
            panel.addView(style)
        }
        val stylePrefs = ime.getSharedPreferences("chatsaathi_style", Context.MODE_PRIVATE)
        if (action == GeminiClient.Action.REPLY) {
            style.setSelection(listOf("Auto", "Natural", "Friendly", "Romantic", "Playful", "Short", "Formal").indexOf(stylePrefs.getString("style", "Auto")).coerceAtLeast(0))
            style.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: AdapterView<*>?) {}
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    stylePrefs.edit().putString("style", style.selectedItem.toString()).apply()
                }
            }
        }
        val row = LinearLayout(ime)
        panel.addView(row)
        fun button(title: String, click: () -> Unit): Button = Button(ime).apply {
            text = title
            textSize = 11f
            setOnClickListener { click() }
            row.addView(this, LinearLayout.LayoutParams(0, -2, 1f))
        }
        var answer = ""
        var busy = false
        var draftToReplace = ""
        val insert = button("Insert") {
            if (!busy && answer.isNotBlank() && sameEditor()) {
                val connection = ime.currentInputConnection ?: return@button
                if (action == GeminiClient.Action.REPLY && draftToReplace.isNotBlank()) {
                    val current = connection.getExtractedText(android.view.inputmethod.ExtractedTextRequest(), 0)
                    if (current == null || current.startOffset != 0 || current.text?.toString() != draftToReplace) { preview.text = "Draft changed. Generate again."; return@button }
                    if (!connection.setSelection(0, draftToReplace.length)) return@button
                } else if (action != GeminiClient.Action.REPLY && selected.isBlank()) {
                    val current = connection.getExtractedText(android.view.inputmethod.ExtractedTextRequest(), 0)
                    if (current == null || current.text?.toString() != source || current.startOffset != 0) return@button
                    connection.setSelection(0, source.length)
                } else if (selected.isNotBlank() && connection.getSelectedText(0)?.toString() != selected) return@button
                if (connection.commitText(answer, 1)) frame.removeView(panel) else preview.text = "Insert failed. Try again."
            }
        }
        insert.isEnabled = false
        val generate = button("Generate") {
            if (busy) return@button
            val credential = runCatching { ApiKeyStore.read(ime) }
            val key = credential.getOrNull()
            if (key.isNullOrBlank()) {
                preview.text = "API key unavailable. Opening settings."
                val intent = android.content.Intent(ime, AiActivity::class.java)
                intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                intent.putExtra("settings_only", true)
                ime.startActivity(intent)
                return@button
            }
            if (source.contains(key) || (smart && screenshot == null)) { preview.text = "No safe input available."; return@button }
            if (source.isBlank() && screenshot == null) { preview.text = "Copy an incoming message or select a screenshot first."; return@button }
            if (!sameEditor()) { preview.text = "Chat changed. Reopen AI Reply."; return@button }
            val connection = ime.currentInputConnection ?: return@button
            insert.isEnabled = false
            busy = true
            preview.text = "Generating..."
            val userDraft = if (action == GeminiClient.Action.REPLY && selected.isBlank()) connection.getExtractedText(android.view.inputmethod.ExtractedTextRequest(), 0)?.text?.toString().orEmpty() else ""
            draftToReplace = userDraft
            val preference = when(action) {
                GeminiClient.Action.TRANSLATE, GeminiClient.Action.TONE -> selector.selectedItem?.toString().orEmpty()
                GeminiClient.Action.REPLY -> "BILINGUAL: " + selector.selectedItem.toString() + "\nPreferred reply style: " + style.selectedItem.toString() + if (userDraft.isNotBlank()) "\nUser draft (translate faithfully): " + userDraft else ""
                else -> ""
            }
            GeminiClient.request(key, "gemini-3-flash-preview", action, if (screenshot != null) "Read the screenshot conversation and draft a reply to the latest incoming message." else source, preference, screenshot?.first, screenshot?.second ?: "image/jpeg") { result ->
                panel.post {
                    busy = false
                    if (panel.parent == frame && sameEditor()) result.onSuccess {
                        if (action == GeminiClient.Action.REPLY) {
                            val parsed = runCatching { org.json.JSONObject(it) }.getOrNull()
                            answer = parsed?.optString("reply").orEmpty().trim()
                            if (parsed?.optString("incoming_translation").isNullOrBlank() || parsed?.optString("reply_translation").isNullOrBlank()) answer = ""
                            preview.text = if (answer.isBlank()) "Invalid bilingual reply. Try again." else "Incoming translation:\n" + parsed?.optString("incoming_translation") + "\n\nReply:\n" + answer + "\n\nReply translation:\n" + parsed?.optString("reply_translation")
                        } else { answer = it; preview.text = it }
                        preview.maxLines = Int.MAX_VALUE
                        scroll.scrollTo(0, 0)
                        row.getChildAt(1)?.let { (it as? Button)?.text = "Regenerate" }
                        insert.isEnabled = answer.isNotBlank()
                    }.onFailure { preview.text = it.message ?: "Request failed" }
                }
            }
        }
        generate.isEnabled = source.isNotBlank() || screenshot != null
        button("Close") { frame.removeView(panel) }
        if (action == GeminiClient.Action.REPLY) {
            val edit = button("Edit") {
                if (busy || answer.isBlank() || !sameEditor()) return@button
                val current = ime.currentInputConnection ?: return@button
                val extracted = current.getExtractedText(android.view.inputmethod.ExtractedTextRequest(), 0)
                if (extracted == null || extracted.startOffset != 0 || !extracted.text.isNullOrEmpty()) {
                    preview.text = "Clear or finish your existing draft before editing the suggestion."
                    return@button
                }
                if (current.commitText(answer, 1)) {
                    preview.text = "Suggestion placed in your chat draft. Edit it using the keyboard; nothing is sent automatically."
                    insert.isEnabled = false
                }
            }
            edit.isEnabled = true
        }
        if (action == GeminiClient.Action.REPLY) {
            button("Screenshot") {
                val intent = android.content.Intent(ime, AiActivity::class.java)
                intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                intent.putExtra("action", "REPLY")
                intent.putExtra("pick_screenshot", true)
                ime.startActivity(intent)
            }
        }
        frame.addView(panel, 1, LinearLayout.LayoutParams(-1, -2))
        if (smart) {
            val service = SmartCaptureService.active
            generate.isEnabled = false
            if (android.os.Build.VERSION.SDK_INT < 34) {
                preview.text = "Smart Reply requires Android 14 or later."
            } else if (service == null) {
                preview.text = "Enable ChatSaathi Smart Reply in Accessibility settings. Smart sends the chat application window to Gemini."
                button("Enable") {
                    ime.startActivity(android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            } else if (runCatching { ApiKeyStore.read(ime) }.getOrNull().isNullOrBlank()) {
                preview.text = "Set your Gemini API key using AI Reply first."
            } else {
                preview.text = "Capturing screen for Gemini..."
                generate.isEnabled = false
                service.capture(editor.packageName) { encoded ->
                    panel.post {
                        if (panel.parent == frame && sameEditor()) {
                            if (encoded == null) preview.text = "Screenshot unavailable. Secure screens cannot be captured."
                            else {
                                screenshot = Pair(encoded, "image/jpeg")
                                generate.isEnabled = true
                                generate.performClick()
                            }
                        }
                    }
                }
            }
        }
    }
}
