package com.alldev.sitewrapper

import android.webkit.WebView
import androidx.webkit.ScriptHandler
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

/**
 * The JavaScript the wrapper adds to pages: the pull-to-refresh guard (see RefreshGuard), the
 * viewport fix that keeps pinch-zoom working and lays pages out wide in desktop mode, and the
 * site's own tweaks from assets/site.js.
 *
 * On any recent WebView these run as each document starts, before the page's own scripts, so
 * nothing visibly jumps once the page has drawn. A WebView too old for that gets them when the
 * page finishes loading instead, which is when the MAUI build ran them.
 */
class PageScripts(private val web: WebView, siteJs: String) {
    private val atDocumentStart = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
    private val site = siteJs.takeIf { it.isNotBlank() }?.let(::siteScript)
    private var viewport: ScriptHandler? = null
    private var desktop = false

    fun install(desktop: Boolean) {
        this.desktop = desktop
        if (!atDocumentStart) return
        add(REFRESH_GUARD)
        site?.let(::add)
        viewport = add(viewportScript(desktop))
    }

    /** Takes effect from the next page load. */
    fun setDesktop(desktop: Boolean) {
        this.desktop = desktop
        if (!atDocumentStart) return
        viewport?.remove()
        viewport = add(viewportScript(desktop))
    }

    fun onPageFinished() {
        if (atDocumentStart) return
        web.evaluateJavascript(listOfNotNull(REFRESH_GUARD, viewportScript(desktop), site).joinToString(";\n"), null)
    }

    private fun add(script: String): ScriptHandler? =
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(web, script, setOf("*"))
        } else {
            null
        }

    companion object {
        /** The name RefreshGuard is given on the page's window. */
        const val BRIDGE = "__siteWrapper"

        // Reports, as each touch starts, whether pulling down there should be left to the page.
        // Runs in every frame, as touches inside an iframe never reach the top page's listeners.
        private val REFRESH_GUARD = """
            (function () {
              var bridge = window.$BRIDGE;
              if (!bridge || window.__siteWrapperRefreshGuard) return;
              window.__siteWrapperRefreshGuard = true;

              function scrollsByItself(el) {
                var overflow = getComputedStyle(el).overflowY;
                return (overflow === 'auto' || overflow === 'scroll' || overflow === 'overlay') &&
                  el.scrollHeight > el.clientHeight + 1;
              }

              function blocks(target) {
                for (var el = target; el && el.nodeType === 1; el = el.parentElement) {
                  if (el === document.body || el === document.documentElement) break;
                  if (scrollsByItself(el)) return true;
                }
                // The top page's own scroll position is checked natively. An iframe's isn't, nor is
                // a <body> that scrolls in place of the page.
                var root = document.scrollingElement || document.documentElement;
                if (window !== window.top && root && root.scrollTop > 0) return true;
                return !!document.body && document.body !== root && document.body.scrollTop > 0;
              }

              var reportedDrag = false;
              document.addEventListener('touchstart', function (e) {
                reportedDrag = false;
                bridge.setRefreshBlocked(blocks(e.target));
              }, { capture: true, passive: true });

              // Something that takes the drag for itself (a map, a slider, a drawing canvas)
              // cancels touchmove. This listener runs after the page's own.
              window.addEventListener('touchmove', function (e) {
                if (e.defaultPrevented && !reportedDrag) {
                  reportedDrag = true;
                  bridge.setRefreshBlocked(true);
                }
              }, { passive: true });
            })();
        """.trimIndent()

        // Mobile: keep the page's viewport but lift any limit on zooming, as the MAUI build did.
        // Desktop: lay the page out at a desktop width, as Chrome's "Desktop site" does; with no
        // viewport tag WebView already uses a wide layout. Watches for the tag until the HTML has
        // been read, so the page is laid out right the first time.
        private fun viewportScript(desktop: Boolean) = """
            (function () {
              if (window !== window.top || window.__siteWrapperViewport) return;
              window.__siteWrapperViewport = true;
              var desktop = $desktop;

              function fix(meta) {
                var content = meta.getAttribute('content') || '';
                var wanted = desktop
                  ? 'width=${DesktopSite.VIEWPORT_WIDTH}'
                  : content.split(/[,;]/)
                      .map(function (part) { return part.trim(); })
                      .filter(function (part) { return part && !/^(user-scalable|maximum-scale)\s*=/i.test(part); })
                      .concat('maximum-scale=5', 'user-scalable=yes')
                      .join(', ');
                if (content !== wanted) meta.setAttribute('content', wanted);
              }

              function fixAll() {
                var metas = document.querySelectorAll('meta[name="viewport" i]');
                for (var i = 0; i < metas.length; i++) fix(metas[i]);
              }

              fixAll();
              if (document.readyState === 'loading') {
                var watcher = new MutationObserver(fixAll);
                watcher.observe(document, { childList: true, subtree: true });
                document.addEventListener('DOMContentLoaded', function () {
                  watcher.disconnect();
                  fixAll();
                }, { once: true });
              }
            })();
        """.trimIndent()

        // Runs site.js in the top page once its HTML is ready and again once it has loaded.
        private fun siteScript(siteJs: String) = """
            (function () {
              if (window !== window.top) return;
              function run() {
                try {
            $siteJs
                } catch (e) {
                  console.error('site.js:', e);
                }
              }
              if (document.readyState === 'complete') { run(); return; }
              document.addEventListener('DOMContentLoaded', run, { once: true });
              window.addEventListener('load', run, { once: true });
            })();
        """.trimIndent()
    }
}
