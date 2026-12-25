package helium314.keyboard.latin.ai

import android.app.Application
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE, application = Application::class)
class V6AiRulesTest {
    @Test fun bilingualReplyReturnsOnlyTargetText() {
        val raw = """{"incoming_translation":"तुम कैसे हो?","reply":"Ça va bien, merci !","reply_translation":"मैं ठीक हूँ, धन्यवाद!"}"""
        val reply = ReplyRules.parseBilingual(raw)
        assertNotNull(reply)
        assertEquals("Ça va bien, merci !", reply?.reply)
        assertEquals("मैं ठीक हूँ, धन्यवाद!", reply?.meaning)
    }
    @Test fun malformedOrIncompleteReplyCannotBeInserted() {
        assertNull(ReplyRules.parseBilingual("""{"reply":"Bonjour"}"""))
        assertNull(ReplyRules.parseBilingual("""{"incoming_translation":"नमस्ते","reply":null,"reply_translation":"नमस्ते"}"""))
        assertNull(ReplyRules.parseBilingual("""{"incoming_translation":"नमस्ते","reply":12,"reply_translation":"नमस्ते"}"""))
        assertNull(ReplyRules.parseBilingual("""{"incoming_translation":"नमस्ते","reply":" ","reply_translation":"नमस्ते"}"""))
        assertNull(ReplyRules.parseBilingual("bad result"))
    }
    @Test fun draftMustStillMatchIncludingEmptyDraft() {
        assertTrue(ReplyRules.unchanged("", ""))
        assertTrue(ReplyRules.unchanged("same", "same"))
        assertFalse(ReplyRules.unchanged("", "new draft"))
        assertFalse(ReplyRules.unchanged("draft", "changed"))
        assertFalse(ReplyRules.unchanged(null, null))
    }
    @Test fun credentialCannotBecomePromptOrOutput() {
        assertTrue(ReplyRules.safeInput("exampleSecret", "hello", "bonjour"))
        assertFalse(ReplyRules.safeInput("exampleSecret", "draft exampleSecret"))
        assertFalse(ReplyRules.safeInput("", "hello"))
    }
    @Test fun modelNamesCannotChangeEndpoint() {
        assertTrue(AiOptions.validModel("gemini-3-flash-preview"))
        assertTrue(AiOptions.validModel("gemini-2.5-flash"))
        assertFalse(AiOptions.validModel(""))
        assertFalse(AiOptions.validModel("../other"))
        assertFalse(AiOptions.validModel("model?key=secret"))
    }
}
