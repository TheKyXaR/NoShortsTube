# NoShorts YouTube — Android prototype v1.2.0

Android app (Java) with a YouTube-like feed, search, embedded playback, Google OAuth authorization, the signed-in user's subscriptions, subscribe actions, and configurable Shorts heuristics.

## Features

- Public YouTube search and popular videos using YouTube Data API v3 + API key.
- Google authorization through Google Play services `AuthorizationClient`.
- List the signed-in user's subscriptions (`subscriptions.list?mine=true`). Tap a channel to see recent videos.
- Subscribe to a channel from a video card (`subscriptions.insert`).
- Configurable filter threshold in seconds (0 disables duration filtering; default 180 seconds).
- Optional filtering for `#shorts` / `#short` in title or description.
- YouTube embedded player for in-app playback (subject to YouTube embedding restrictions).
- Video duration badges on feed cards (`m:ss` / `h:mm:ss`).
- Light and dark themes with a persistent toggle in Settings.
- Bottom navigation: Feed, Subscriptions, Settings; search remains in the top search field.
- Popular-video categories: Home, Music (YouTube category 10), Gaming (20), and Science & Technology (28).

## Categories and playback

The category chips filter the popular feed using YouTube Data API `videoCategoryId`. The Home chip requests the general popular feed. Search results are not category-filtered. Playback opens an embedded YouTube IFrame player inside the app; some videos cannot be embedded because of the uploader's settings or YouTube restrictions.

## Important Shorts limitation

YouTube Data API v3 does **not** expose a reliable `isShort` property or a dependable video orientation field. This app therefore uses two configurable signals: duration and the presence of `#shorts` / `#short` in the title or description. This is only a heuristic. It can hide ordinary short videos and may fail to identify Shorts that exceed the duration threshold or do not use those tags.

## Google Cloud setup

1. Create a project in Google Cloud Console and enable **YouTube Data API v3**.
2. Create an API key for public search/video metadata. Restrict it to YouTube Data API v3. For production, restrict it to this Android package and signing certificate where supported.
3. Configure the OAuth consent screen. During development, add the Google account you will test with as a test user if the app is in Testing mode.
4. Create an **OAuth client ID → Android** with package name `com.retroman.noshorts` and the SHA-1 fingerprint of the signing certificate used to install the app. For a debug build, obtain it in Android Studio/Gradle using the `signingReport` task.
5. If Google OAuth reports `UNREGISTERED_ON_API_CONSOLE` (status 8), verify that the Android OAuth client uses the exact package name and SHA-1 of the certificate used to install the app. A Web OAuth client ID or a mismatched SHA-1 will not fix this error.
6. The app requests `https://www.googleapis.com/auth/youtube.force-ssl` because it both reads the user's subscription list and creates subscriptions. This is a sensitive YouTube scope; Google may require OAuth verification before public release. The user must explicitly grant access.
7. Paste the API key into the app's settings. OAuth uses the Android app identity and Google Play services; no client secret belongs in the APK.

## Build

Open the `NoShortsYouTube` folder in Android Studio (with Android Gradle Plugin 8.7.3 or compatible), allow Gradle sync, install Android SDK Platform 35, then use **Build → Build Bundle(s) / APK(s) → Build APK(s)**.

Dependency: `com.google.android.gms:play-services-auth:22.0.0`.

## Notes

- This is an independent client, not an official YouTube app. It does not reproduce YouTube's personalized recommendation algorithm.
- Video playback is handled by YouTube's embedded player and remains subject to YouTube embedding restrictions.
- OAuth access tokens are kept in memory and obtained through Google Play services when needed; the app does not store a Google password or client secret.
- For a public release, add a privacy policy and complete Google's OAuth verification requirements for the requested YouTube scope.


### Мінімальна версія Android

Починаючи з цієї збірки, `minSdk` встановлено на 24 (Android 7.0), оскільки `play-services-auth:22.0.0` вимагає API 24. Пристрої з Android 6.0 (API 23) цю версію застосунку встановити не зможуть.
