# The page calls these through window.__siteWrapper, so R8 mustn't rename or drop them.
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
