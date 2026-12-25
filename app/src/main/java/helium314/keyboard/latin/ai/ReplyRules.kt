package helium314.keyboard.latin.ai

import org.json.JSONObject

/** Shared reply validation: keep only reviewed foreign-language text for insertion. */
object ReplyRules {
    data class Bilingual(val incoming: String, val reply: String, val meaning: String)
    fun parseBilingual(raw: String): Bilingual? = runCatching {
        val obj = JSONObject(raw)
        fun field(key: String): String = (obj.opt(key) as? String)?.trim().orEmpty()
        val result = Bilingual(field("incoming_translation"), field("reply"), field("reply_translation"))
        result.takeIf { it.incoming.isNotBlank() && it.reply.isNotBlank() && it.meaning.isNotBlank() }
    }.getOrNull()
    fun unchanged(before: String?, after: String?): Boolean = before != null && before == after
    fun safeInput(key: String, vararg items: String): Boolean =
        key.isNotBlank() && items.none { it.contains(key) }
}
