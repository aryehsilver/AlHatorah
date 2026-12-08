# Al Hatorah

The Al Hatorah Android app: [alhatorah.org](https://alhatorah.org) full-screen in a WebView, with
a floating menu and the little things that make it feel like an app. Native Android (Kotlin,
plain Android views), built from the Site Wrapper Template (aryehsilver/SiteWrapperTemplate at
`e0440c9`). It replaces the .NET MAUI app, whose last version (10 / 5.0.0) is `43aa97b` here.

## Locked to alhatorah.org

The app only ever shows pages on alhatorah.org and its subdomains (`internalHosts` in
`site.properties`), as the MAUI app did:

- There's no Edit URL in the menu (`allowUrlEdit=false`).
- Links, redirects, `window.open` and form posts to any other site open in the browser instead.
  A page from another site that somehow starts loading anyway is stopped, opened in the
  browser, and the app goes back to the site.
- Long-pressing a link to another site offers only to open it in the browser (if the phone has
  one), copy it or share it: not open, split screen or preview.
- Split screen and preview keep to the site in the same way.
- Links from other apps open in the app only if they're on the site, so an app can't send it
  anywhere else. Links to alhatorah.org and its subdomains offer to open in the app.
- The saved last page is only reopened if it's on the site.

These are the template's own `internalHosts` checks, tightened so that every way of loading a
page goes through them; they're worth taking back into the template.

## Changing the app

1. **`site.properties`**: app name, application id, version, start page, which hosts stay in
   the app, the app-link host, whether the menu offers "Edit URL", the prefix of the saved
   preference keys (`AH`, as the MAUI app used), and the brand and refresh-spinner colours.
2. **`app/src/main/assets/site.js`**: page tweaks (hiding elements, recolouring). It runs on
   each page once its HTML is ready and again once it has loaded. Leave it empty if the site
   needs nothing.
3. **Icon and splash**: the MAUI app's logo, on white. `mipmap-*/ic_launcher_foreground.png`
   (the launcher icon, the logo 52dp wide on its 108dp canvas) and `drawable-*/splash_logo.png`
   (the splash), made from its 240px `splash.png`, so the largest sizes are scaled up; a bigger
   logo would make them sharper.
4. **Signing**: release builds use the key in a git-ignored `keystore.properties` at the root
   (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`). It must be the key the app was
   first published with, or the update won't install over it: for Al Hatorah that's the
   "All Dev" keystore Visual Studio made (certificate CN=All Dev). Without the file, or with its
   passwords blank, release builds are signed with the debug key.

## Building

```
./gradlew assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

Debug builds (`./gradlew installDebug`) get a `.debug` id and "(debug)" name, so they install
beside the real app rather than over it.

## What it does

- Opens the last page visited (the start page on a fresh install), scrolled to where it was
  left. While it loads, a picture of it as it was left shows in its place, so it's there at once;
  the live page takes over when it has loaded. (On a fresh install, a splash shows instead until
  the page first draws.)
- Pull down to refresh, except where the finger lands in something that scrolls by itself (a
  modal, a side panel) or that takes the drag (a map, a slider).
- Floating "⋯" menu: back, forward, refresh, desktop/mobile site, and clear cookies and cache
  (the template's Edit URL is turned off). Hold the ⋯ button to drag it; it settles against the
  nearer side and stays there.
- Long-press a link to open it, open it in split screen, or preview it in a sheet over the page
  (as in Chrome; drag it down or tap outside to close, or open it from there). Copy and share
  are icons beside the link. "Open link in browser" is offered only if the phone has a browser,
  which is checked once as the app starts.
- Split screen puts the link in the other half of the screen: below the page in portrait,
  beside it in landscape. Drag the bar between them to resize; the second half's bar closes it
  or moves its page into the main view. Back works in whichever half was touched last. It's
  built into the app, as Android 12 phones can't start the system's split screen from an app.
- Dialogs have rounded corners and follow the phone's light or dark mode.
- A home-screen widget ("Current page", 4×3 by default, any size) shows the page as it was when
  the app last went into the background, under its title, site and the time. Widgets can't run
  web pages, so it's a picture; tapping it goes back to the page in the app.
  Debug builds have a widget gallery for checking its sizes (see `WidgetGalleryActivity`).
- Full-screen video, file uploads, pinch-zoom on every page.
- Links to other sites open in the browser; `tel:`, `mailto:`, `intent:` and other app links
  open their apps.
- Back goes back a page; app links to the site open in it.

The last page and the desktop-site choice are kept under the same preference keys the MAUI app
used (`AHStartUrl`, `AHDesktopMode`), so updating over it keeps them.

Android 11 (API 30) is the minimum, as in the template; the MAUI app ran on Android 5 and up.
