// Native macOS WebKit host exercise of the exact Web directory copied into the built iOS app.
// Not an iPhone simulator/device test. No provider/user content or external requests.
import Foundation
import AppKit
import WebKit

func fail(_ text: String) -> Never {
    fputs("Attribution probe failed: \(text)\n", stderr)
    exit(1)
}
func waitFor(_ label: String, limit: TimeInterval = 30, condition: () -> Bool) {
    let end = Date().addingTimeInterval(limit)
    while Date() < end {
        if condition() { return }
        RunLoop.current.run(until: Date().addingTimeInterval(0.05))
    }
    fail(label)
}
final class Delegate: NSObject, WKNavigationDelegate, WKScriptMessageHandler {
    var loaded = false
    var errorText: String?
    func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) { loaded = true }
    func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error) { errorText = error.localizedDescription }
    func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error) { errorText = error.localizedDescription }
    func webView(_ webView: WKWebView, decidePolicyFor navigationAction: WKNavigationAction, decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
        guard let url = navigationAction.request.url else { decisionHandler(.cancel); return }
        decisionHandler(url.isFileURL || url.absoluteString == "about:blank" ? .allow : .cancel)
    }
    func userContentController(_ userContentController: WKUserContentController, didReceive message: WKScriptMessage) {
        // Deliberately do not access native playback/provider/network in this isolated probe.
    }
}
guard CommandLine.arguments.count == 2 else { fail("expected actual built app path") }
let app = URL(fileURLWithPath: CommandLine.arguments[1], isDirectory: true)
let root = app.appendingPathComponent("Web", isDirectory: true)
let index = root.appendingPathComponent("index.html")
guard FileManager.default.fileExists(atPath: index.path) else { fail("missing app resource") }
_ = NSApplication.shared
let config = WKWebViewConfiguration()
config.websiteDataStore = .nonPersistent()
let delegate = Delegate()
for n in ["eliteNativePlay","eliteNativeStop","eliteGuideFetch"] {
    config.userContentController.add(delegate, name: n)
}
let ruleJSON = #"[{"trigger":{"url-filter":"^https?://.*"},"action":{"type":"block"}}]"#
var ruleReady = false
var ruleError: String?
WKContentRuleListStore.default().compileContentRuleList(forIdentifier: "elite-attribution-offline", encodedContentRuleList: ruleJSON) { rule, error in
    if let rule = rule { config.userContentController.add(rule) } else { ruleError = error?.localizedDescription ?? "missing rule" }
    ruleReady = true
}
waitFor("offline content rule", condition: { ruleReady })
if let e = ruleError { fail(e) }
let view = WKWebView(frame: NSRect(x: 0, y: 0, width: 390, height: 844), configuration: config)
view.navigationDelegate = delegate
let window = NSWindow(contentRect: NSRect(x: 0, y: 0, width: 390, height: 844), styleMask: [.borderless], backing: .buffered, defer: false)
window.contentView = view
window.orderFrontRegardless()
view.loadFileURL(index, allowingReadAccessTo: root)
waitFor("actual app local Web resource load", condition: { delegate.loaded || delegate.errorText != nil })
if let e = delegate.errorText { fail(e) }
func evaluate(_ js: String) -> Any? {
    var done = false
    var result: Any?
    var err: Error?
    view.evaluateJavaScript(js) { value, error in result = value; err = error; done = true }
    waitFor("JS result", limit: 10, condition: { done })
    if let e = err { fail(e.localizedDescription) }
    return result
}
func yes(_ js: String) -> Bool { evaluate(js) as? Bool == true }
waitFor("existing app Home initialized", condition: { yes("document.body.dataset.screen === 'home' && !!document.querySelector('#home184 [data-mode=live]') && document.querySelector('#nav [data-mode=home]').classList.contains('active')") })
guard yes("(() => { const b=document.querySelector('#home184 [data-mode=live]'); if(!b || !b.getClientRects().length) return false; b.click(); return true; })()") else { fail("Home Live TV not visible") }
waitFor("existing app Live screen", condition: { yes("document.body.dataset.screen === 'live'") })
guard yes("(() => { const b=document.querySelector('#nav [data-mode=settings]'); if(!b || !b.getClientRects().length) return false; b.click(); return true; })()") else { fail("Settings navigation not visible") }
waitFor("actual Settings panel visible", condition: { yes("document.body.dataset.screen === 'settings' && !document.getElementById('settings').hidden") })
guard yes("typeof window.EliteAttributionData === 'undefined'") else { fail("notices loaded before user opens them") }
guard yes("(() => { const s=document.querySelector('#eliteAttribution377 > summary'); if(!s || !s.getClientRects().length) return false; s.click(); return true; })()") else { fail("attribution disclosure unreachable") }
waitFor("bundled attribution lazy loaded", condition: { yes("document.querySelectorAll('#eliteAttributionContent377 [data-component]').length === 47 && window.EliteAttributionData.entries.length === 47") })
guard yes("(() => { const n=document.querySelector('[data-component=freetype] > summary'); if(!n) return false; n.click(); return true; })()") else { fail("FreeType entry missing") }
waitFor("actual FreeType source notice disclosure", condition: { yes("document.querySelectorAll('[data-component=freetype] > details').length > 0") })
guard yes("(() => { const n=Array.from(document.querySelectorAll('[data-component=freetype] > details > summary')).find(x=>x.textContent.includes('FTL.TXT')); if(!n) return false; n.click(); return true; })()") else { fail("FreeType exact notice unreachable") }
waitFor("actual FreeType notice text and provenance hash displayed", condition: { yes("Array.from(document.querySelectorAll('[data-component=freetype] pre')).some(n=>n.textContent.includes('The FreeType Project LICENSE')) && document.querySelector('[data-component=freetype]').textContent.includes('08c135755dd589039470f1fdbb400daaabaaa50d0b366d19cebff4d22986baa1')") })
print("PASS native WebKit: actual app Home > Live TV > Settings > attribution, lazy local 47 entries, exact FreeType license text and source hash visible. External network blocked; no iPhone physical acceptance.")
