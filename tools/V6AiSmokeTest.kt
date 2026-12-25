package helium314.keyboard.latin.ai

/** Host-side checks against actual production Kotlin source, without invoking Android services. */
fun main() {
    val good = ReplyRules.parseBilingual("""{"incoming_translation":"तुम कैसे हो?","reply":"Ça va bien, merci !","reply_translation":"मैं ठीक हूँ, धन्यवाद!"}""")
    check(good?.reply == "Ça va bien, merci !")
    check(good?.meaning == "मैं ठीक हूँ, धन्यवाद!")
    println("PASS: only target-language reply selected from bilingual result")

    listOf(
        """{"reply":"Bonjour"}""",
        """{"incoming_translation":"नमस्ते","reply":null,"reply_translation":"नमस्ते"}""",
        """{"incoming_translation":"नमस्ते","reply":12,"reply_translation":"नमस्ते"}""",
        """{"incoming_translation":"नमस्ते","reply":" ","reply_translation":"नमस्ते"}""",
        "bad result"
    ).forEach { check(ReplyRules.parseBilingual(it) == null) }
    println("PASS: incomplete, empty and malformed results rejected")

    check(ReplyRules.unchanged("", ""))
    check(ReplyRules.unchanged("same", "same"))
    check(!ReplyRules.unchanged("", "new draft"))
    check(!ReplyRules.unchanged("draft", "changed"))
    check(!ReplyRules.unchanged(null, null))
    println("PASS: changed or unavailable drafts rejected")

    check(ReplyRules.safeInput("exampleSecret", "hello", "bonjour"))
    check(!ReplyRules.safeInput("exampleSecret", "draft exampleSecret"))
    check(!ReplyRules.safeInput("", "hello"))
    println("PASS: private credential guard")

    check(AiOptions.validModel("gemini-3-flash-preview"))
    check(AiOptions.validModel("gemini-2.5-flash"))
    check(!AiOptions.validModel(""))
    check(!AiOptions.validModel("../other"))
    check(!AiOptions.validModel("model?key=secret"))
    println("PASS: model ID endpoint validation")
    println("All five V6 AI rule groups passed.")
}
