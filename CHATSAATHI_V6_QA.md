# ChatSaathi V6 — release verification

## Automated checks
The V6 APK workflow generates the debug APK. The separate Test ChatSaathi V6 AI rules workflow runs tools/test-v6-ai.sh against the actual ReplyRules.kt and AiOptions.kt production sources (bilingual JSON, draft equality, credential guard, model validation). These are host-side rules tests, not Android UI or live AI quality tests.

## Android device acceptance (not covered by unit tests)
1. Preserve the installed working V5 and its API key. V6.0.2 has its own application ID (com.chatsaathi.keyboard.v6.debug), provider authorities, label, and APK filename, so it is designed for a side-by-side clean install. Enable V6 as a separate keyboard and re-enter the Gemini key from its source. Old V5 remains unchanged. The APK pipeline verifies the separate package, provider authorities, label, signature and absence of broad sensitive access. Future in-place V6 updates must use the same private signing key; the current CI debug signature may vary by runner until a persistent private signing setup is configured.
2. Enable ChatSaathi and open a normal chat. Copy a French message; tap AI Reply, choose Hindi, Generate. Verify Hindi incoming meaning, natural French suggestion, Hindi reply meaning; Insert / Edit must place only the French suggestion, restore the regular keyboard, not send.
3. Type a Hindi draft with a copied French message, tap AI Reply and Generate. Verify only a faithful French translation is inserted. Test Malagasy, Arabic, English, mixed French/Malagasy.
4. Try Translate, Improve and Tone on selected text and an entire draft. Verify result preserves meaning. Switch chats or hide the keyboard while generating; no old result should be insertable. Check private/password fields do not enable AI.
5. V6.0.2 deliberately has no Accessibility service, contacts permission, SMS or notification listener. Take a screenshot with the phone, tap Image on ChatSaathi, choose the intended chat screenshot via the Android document picker, return to the same chat, tap Image or AI Reply, review and explicitly Generate. There is no automatic capture, no background screen reading, and no automatic send. Keep Play Protect enabled.
6. Test More → Screenshot: select a JPG/PNG/WebP, return to the same chat and tap AI Reply; review and Generate. Test picker cancellation and expiry.
7. More → Voice: use installed recognizer, return to same chat and tap AI Reply or Translate. Review transcript; verify no automatic message sends. An existing typed draft is not overwritten by a voice translation.
8. More → Settings: save main and optional alternate supported Gemini model IDs; select alternate in More and generate. Check invalid model, quota, missing key and offline messages. No silent fallback or additional API request.
9. Save a contact alias and notes, reopen AI Reply, explicitly select profile in More, generate; reopen another chat and verify default No profile. Delete profile. Notes are encrypted, only selected notes are sent, no automatic chat history.
10. At portrait orientation, open AI panel and verify normal key rows hide instead of adding height. Check that the chat send button is still accessible and Keyboard restores normal keys. Check rotation and different chat apps.

Physical-device validation requires the user's phone and configured API credentials, not repository access.
