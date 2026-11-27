package com.jubersaleem.mobilegamingstreamer

const val TermsText = """
Last updated: 20 November 2026

1. About the app
ARCSTREAM is an independent Android application developed by Juber Saleem. It provides tools to capture a user-selected screen or app and send a live audiovisual stream to an RTMP destination chosen by the user.

2. Your responsibility
You are responsible for the stream URL, stream key, content, gameplay, audio, chat and destination account that you use. Keep your stream key private. Do not stream content unless you have the rights and permissions required to do so. Obtain appropriate consent before broadcasting another person's voice or other personal information.

3. Platform and game rules
You must follow the terms, community rules, copyright requirements and applicable laws of the game, streaming service and any other service you use. This app does not grant rights to game content, music, chat, logos or other third-party material.

4. Permissions and user control
Screen capture starts only after Android's system confirmation. Microphone access requires Android permission. The optional floating control requires Display over other apps permission. The Accessibility service is used for microphone concurrency during gameplay; it is not intended to inspect screen content or automate gameplay. You can disable permissions or stop a stream at any time in Android settings or in the app.

5. Availability and limitations
The app is provided on an evolving development basis. Compatibility, video quality, audio capture, network delivery and uptime are not guaranteed. Android, device manufacturers, games and streaming platforms may restrict capture or change their behaviour.

6. Acceptable use
Do not use the app for unlawful streaming, harassment, privacy violations, copyright infringement, cheating, circumvention of platform restrictions or any activity that harms others.

7. Third-party services
RTMP destinations, YouTube chat and other third-party services are governed by their own terms and privacy policies. We do not control their availability, moderation, retention or processing.

8. Disclaimer and liability
To the maximum extent permitted by applicable law, the app is provided “as is” and “as available”, without warranties of uninterrupted service or fitness for a particular purpose. Nothing in these terms excludes liability that cannot legally be excluded.

9. Changes
These terms may be updated as the app develops. The latest version will be shown in the app and on the project's published policy page.

10. Contact
For app support or policy questions, use the project's issue tracker:
https://github.com/JUBERSALEEM/MobileGamingStreamer/issues
"""

const val PrivacyText = """
Last updated: 20 November 2026

Developer: Juber Saleem
App: ARCSTREAM

This policy describes the current development build. It must be reviewed and kept accurate whenever app code, SDKs, destinations or data practices change.

1. Information handled by the app
• Screen video: Android MediaProjection captures the screen or app window you explicitly select after Android displays its system consent prompt.
• Microphone audio: if you choose a microphone or mixed audio mode, the app uses the microphone after Android permission is granted. Audio may include your voice and nearby sounds.
• Internal playback audio: if you choose game or mixed audio, the app requests Android playback capture. Android and the game can restrict which audio is capturable; teammate voice chat is not guaranteed to be included.
• Stream destination and key: the RTMP/RTMPS server address and stream key you enter are used to establish the stream. If “Remember key securely on this device” is enabled, the key is encrypted with an Android Keystore AES-GCM key and its ciphertext is stored only in app-private local storage. If disabled, the key remains in memory for the current app process and is not saved. The key is sent only to the RTMP/RTMPS destination you configure.
• Optional overlay: if enabled, the floating control displays stream status and controls over other apps.
• Accessibility service: the service supports microphone capture while a game uses voice chat. It does not retrieve window content, read text on screen, inspect UI nodes, click controls or automate gameplay. It remains enabled until you turn it off in Android Settings, but has no active accessibility event subscriptions and does not read screen content, inspect UI controls or automate gameplay.
• Optional YouTube chat: if you link YouTube in Settings → Accounts & Integrations, the app asks Google to authorize the youtube.readonly and youtube scopes so it can read and send live-chat messages on your live broadcasts through the official YouTube Data API. The grant lives in your Google account; access tokens stay in Google Play services' cache and on-device memory only, and nothing token-shaped is stored by the app. Google/YouTube may process information under Google's own terms and privacy policy.
• Optional Twitch chat: if you link Twitch, the app uses the Twitch device-code flow with the chat:read and chat:edit scopes to read and send chat and to show viewer counts. Tokens are encrypted with an Android Keystore key and stored only in app-private local storage. Twitch may process information under its own terms and privacy policy.

2. How streaming works
When you start a broadcast, selected screen video and selected audio are sent over your network to the RTMP/RTMPS endpoint you entered. That endpoint and the streaming platform may process, relay, record or make the stream public according to their own settings and policies. Use RTMPS where your provider supports it. Plain RTMP does not encrypt the stream in transit.

3. Local processing and developer collection
The current development build does not require an account and does not include developer-operated analytics, advertising or a developer cloud account service. Temporary interface state is stored locally on the device. An optional stream key is stored locally only when the user enables secure key remembering; the encrypted value is protected by Android Keystore. The developer does not receive a copy of your stream through a separate ARCSTREAM server. Your chosen streaming provider receives the stream.

4. Permissions
• RECORD_AUDIO: microphone audio when the selected audio mode needs it.
• MediaProjection consent: screen/app video and eligible internal playback audio for a broadcast you initiate.
• Accessibility service: microphone concurrency support during gameplay as described above.
• Display over other apps: optional floating controls.
• Notifications: persistent broadcast status and stop control.
• Internet: connect to your selected RTMP/RTMPS destination and reach the YouTube/Twitch chat APIs when linked.

5. Sharing and retention
Audiovisual content is sent to the destination you choose. The destination provider's collection, retention, access and deletion practices are controlled by that provider. The app does not operate a separate stream archive or developer-operated analytics backend in this build. Android may retain system diagnostics according to device settings.

6. Security
Keep your stream key confidential and use a secure RTMPS endpoint where available. Anyone with access to your stream key may be able to broadcast to your channel. Do not share sensitive information on screen or in voice chat.

7. Children
This app is not designed specifically for children. Parents and guardians should supervise minors' streaming, microphone use and sharing of personal information.

8. Your choices
You can stop capture from the app, floating control or Android notification. You can revoke microphone, notification, overlay or Accessibility permissions in Android settings. You can unlink YouTube or Twitch in Settings → Accounts & Integrations; unlinking clears the authorization on this device and stops the chat connection. You can also revoke access on the provider side (your Google Account security settings or Twitch Settings → Connections). Uninstalling the app removes its local app data, subject to Android behaviour.

9. Changes to this policy
This policy will be updated if app functionality, SDKs or data practices change. The Play Store Data safety form must describe the exact release build and every included SDK.

10. Contact
For privacy questions or support, use:
https://github.com/JUBERSALEEM/MobileGamingStreamer/issues
"""
