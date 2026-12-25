package helium314.keyboard.latin.ai

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Explicit, local contact notes. Chat history is never collected or saved. */
object AiOptions {
    const val DEFAULT_MODEL = "gemini-3-flash-preview"
    fun validModel(value: String) = value.matches(Regex("[A-Za-z0-9._-]{1,100}"))
    private fun prefs(c: Context) = c.getSharedPreferences("chatsaathi_ai_options_v6", Context.MODE_PRIVATE)
    fun mainModel(c: Context) = prefs(c).getString("main_model", DEFAULT_MODEL)?.takeIf(::validModel) ?: DEFAULT_MODEL
    fun alternateModel(c: Context) = prefs(c).getString("alternate_model", "")?.takeIf(::validModel).orEmpty()
    fun saveModels(c: Context, main: String, alternate: String) {
        require(validModel(main) && (alternate.isEmpty() || validModel(alternate))) { "Invalid model ID" }
        check(prefs(c).edit().putString("main_model", main).putString("alternate_model", alternate).commit())
    }
    fun customLanguage(c: Context) = prefs(c).getString("custom_language", "").orEmpty()
    fun saveCustomLanguage(c: Context, value: String) {
        require(value.length <= 40 && value.none { it.isISOControl() })
        check(prefs(c).edit().putString("custom_language", value).commit())
    }
    fun smartAllowed(c: Context) = prefs(c).getBoolean("smart_allowed", false)
    fun allowSmart(c: Context, allowed: Boolean) { prefs(c).edit().putBoolean("smart_allowed", allowed).apply() }
}

object ContactProfiles {
    const val SLOTS = 6
    data class Profile(val slot: Int, val name: String, val notes: String)
    private const val ALIAS = "chatsaathi_contact_notes_v6"
    private fun prefs(c: Context): android.content.SharedPreferences {
        // Public Android API: the app uses device-protected storage. Store only AES-GCM
        // ciphertext there, and do not load/save contact data before user unlock.
        if (Build.VERSION.SDK_INT >= 24) {
            val user = c.getSystemService(Context.USER_SERVICE) as android.os.UserManager
            check(user.isUserUnlocked) { "Unlock your phone to use contact profiles" }
        }
        return c.getSharedPreferences("chatsaathi_contact_profiles", Context.MODE_PRIVATE)
    }

    private fun key(): SecretKey {
        check(Build.VERSION.SDK_INT >= 23)
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }

    @Synchronized fun read(c: Context, slot: Int): Profile? {
        require(slot in 1..SLOTS)
        val raw = prefs(c).getString("slot_$slot", null) ?: return null
        val parts = raw.split(":", limit = 2)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP)))
        cipher.updateAAD(slot.toString().toByteArray(Charsets.UTF_8))
        val obj = JSONObject(String(cipher.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)), Charsets.UTF_8))
        return Profile(slot, obj.getString("name"), obj.getString("notes"))
    }

    @Synchronized fun save(c: Context, slot: Int, name: String, notes: String) {
        require(slot in 1..SLOTS && name.isNotBlank() && name.length <= 40 && notes.length <= 800)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        cipher.updateAAD(slot.toString().toByteArray(Charsets.UTF_8))
        val bytes = JSONObject().put("name", name.trim()).put("notes", notes.trim()).toString().toByteArray(Charsets.UTF_8)
        val encoded = Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + ":" +
            Base64.encodeToString(cipher.doFinal(bytes), Base64.NO_WRAP)
        check(prefs(c).edit().putString("slot_$slot", encoded).commit())
    }

    @Synchronized fun remove(c: Context, slot: Int) {
        require(slot in 1..SLOTS)
        check(prefs(c).edit().remove("slot_$slot").commit())
    }

    fun all(c: Context): List<Profile> = (1..SLOTS).mapNotNull { read(c, it) }
}
