# ChatSaathi V6 — release verification

## Automated checks
The V6 APK workflow generates the debug APK. The separate Test ChatSaathi V6 AI rules workflow runs tools/test-v6-ai.sh against the actual ReplyRules.kt and AiOptions.kt production sources (bilingual JSON, draft equality, credential guard, model validation). These are host-side rules tests, not Android UI or live AI quality tests.

## Android device acceptance (not covered by unit tests)
1. Preserve the installed working V5 and its API key. V6 debug uses the same application ID; check update/signing compatibility before uninstalling anything.
2. Enable ChatSaathi and open a normal chat. Copy a French message; tap AI Reply, choose Hindi, Generate. Verify Hindi incoming meaning, natural French suggestion, Hindi reply meaning; Insert / Edit must place only the French suggestion, restore the regular keyboard, not send.
3. Type a Hindi draft with a copied French message, tap AI Reply and Generate. Verify only a faithful French translation is inserted. Test Malagasy, Arabic, English, mixed French/Malagasy.
4. Try Translate, Improve and Tone on selected text and an entire draft. Verify result preserves meaning. Switch chats or hide the keyboard while generating; no old result should be insertable. Check private/password fields do not enable AI.
5. On Android 14+, tap Smart; read consent, enable service if needed, then tap Smart again. Verify only active chat app window is captured, no clipboard is used, no gallery opens, and no auto-send. A secure screen or inactive/mismatched window must fail safely. Revoke Smart permission in Settings.
6. Test More → Screenshot: select a JPG/PNG/WebP, return to the same chat and tap AI Reply; review and Generate. Test picker cancellation and expiry.
7. More → Voice: use installed recognizer, return to same chat and tap AI Reply or Translate. Review transcript; verify no automatic message sends. An existing typed draft is not overwritten by a voice translation.
8. More → Settings: save main and optional alternate supported Gemini model IDs; select alternate in More and generate. Check invalid model, quota, missing key and offline messages. No silent fallback or additional API request.
9. Save a contact alias and notes, reopen AI Reply, explicitly select profile in More, generate; reopen another chat and verify default No profile. Delete profile. Notes are encrypted, only selected notes are sent, no automatic chat history.
10. At portrait orientation, open AI panel and verify normal key rows hide instead of adding height. Check that the chat send button is still accessible and Keyboard restores normal keys. Check rotation and different chat apps.

Physical-device validation requires the user's phone and configured API credentials, not repository access.
