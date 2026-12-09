# Abdelwahab Darifi Portfolio — Android APK

WebView wrapper around the exported portfolio page. The page is bundled
locally (`assets/index.html`, byte-identical to the exported file) so the
portfolio opens offline; the WebGL foil cloth still needs internet for the
three.js CDN, like the web version.

- App name: Abdelwahab Darifi Portfolio
- Package: `com.darifi.portfolio`, versionCode 9, versionName 1.3.3 (top-bar fix, real cause found: a WebView ignores setPadding for its page content, so v1.3.1/v1.3.2 padded the WebView and nothing moved — the WebView now sits inside a FrameLayout container whose top padding (status-bar height) pushes the whole page, logo and menu below the clock/battery; previous 1.3.2 linked the contact form to abdelwahab.darifi@gmail.com via the visitor's email app instead of a .txt download, 1.3.1 added `safe-area-inset-top` padding and a solid dark status bar, 1.3.0 added smooth motion throughout: hero entrance, floating foil/portrait, scroll reveals, hover lift and glow, animated counters, parallax)
- minSdk 22, targetSdk 35 (Android 15)
- Signed with a dedicated release key (`.build/portfolio-release.keystore`,
  alias `portfolio`, CN=Abdelwahab Darifi) — same manual pipeline as the
  BaloBali APKs: aapt2 → javac → d8 → zipalign → apksigner (Gradle's daemon
  is blocked in this VM, so Gradle was not used). Dex is STORED, not
  compressed (the v1 BaloBali install bug).

## Behaviour

- Home page is the bundled portfolio; back button walks WebView history.
- External links (stylefdar.com, balobali.ma, GitHub) and mailto:/tel: open
  in the system browser / app, not inside the WebView.
- The CV download button (a base64 `data:` PDF link in the page) is caught
  by the app's DownloadListener, decoded, and saved to the phone's
  Downloads as `Abdelwahab-Darifi-CV.pdf`. A copy of the CV PDF is also
  bundled at `assets/Abdelwahab-Darifi-CV.pdf` as a fallback.
- The contact form's message file uses a `blob:` URL, which Android WebView
  cannot hand to native code — tapping it shows a toast saying to use the
  browser version instead. Nothing crashes.

## Rebuild

```bash
python3 tools/build_portfolio_apk.py
```

## Install on a phone

Do NOT tap the APK inside the Muse chat app ("No apps can perform this
action"). Download it in Chrome, then open Files > Downloads, tap
`Abdelwahab-Darifi-Portfolio.apk`, and allow "Install unknown apps" when
asked.

## What's on GitHub

This whole app folder is in the portfolio repo at
https://github.com/darifi23/Abdelwahab-Darifi-Portfolio- under
`android-app/` — manifest, `MainActivity.java`, layout, styles, the build
script, this README, and the bundled `assets/index.html` (the same file as
the repo's root `index.html`).

Not in the repo, because GitHub pushes here only accept text files: the
built APK and its `.idsig`, the release keystore (`.build/`, never share it),
the launcher icons (`res/mipmap-*/ic_launcher.png`), and the bundled CV PDF
(`assets/Abdelwahab-Darifi-CV.pdf`). To build from the repo copy, put the
icons and the CV PDF back from the local project first — everything else
needed to build is there.
