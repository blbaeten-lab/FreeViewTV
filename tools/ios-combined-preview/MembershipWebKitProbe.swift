// Native macOS WebKit host exercise of the exact Web directory copied into the built iOS app.
// Not an iPhone simulator/device test. No provider/user content or external requests.
import Foundation
import AppKit
import WebKit

func fail(_ text: String) -> Never {
    fputs("Membership preview probe failed: \(text)\n", stderr)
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
    var bridgeCalls = 0
    var errorText: String?
    func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) { loaded = true }
    func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error) { errorText = error.localizedDescription }
    func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error) { errorText = error.localizedDescription }
    func webView(_ webView: WKWebView, decidePolicyFor navigationAction: WKNavigationAction, decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
        guard let url = navigationAction.request.url else { decisionHandler(.cancel); return }
        decisionHandler(url.isFileURL || url.absoluteString == "about:blank" ? .allow : .cancel)
    }
    func userContentController(_ userContentController: WKUserContentController, didReceive message: WKScriptMessage) {
        bridgeCalls += 1 // No native playback, network, or account action is executed.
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
WKContentRuleListStore.default().compileContentRuleList(forIdentifier: "elite-membership-preview-offline", encodedContentRuleList: ruleJSON) { rule, error in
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

guard yes("location.protocol === 'file:' && !document.getElementById('membershipPreview377').hidden") else { fail("local native-only preview not mounted") }
guard yes("(() => { const p=document.getElementById('membershipPreview377'); p.querySelector('summary').click(); return p.open; })()") else { fail("preview disclosure not accessible") }
let bridgeBaseline = delegate.bridgeCalls
guard yes("(() => { const q=id=>document.getElementById(id);return q('membershipPlan377').value==='MONTHLY'&&!q('membershipAck377').checked&&q('membershipTerms377').textContent.includes('14 days')&&q('membershipTerms377').textContent.includes('If billed through the App Store, cancel at least 24 hours before the trial ends')&&q('membershipReadiness377').textContent.includes('no approved prices'); })()") else { fail("initial terms mismatch") }
guard yes("(() => { const q=id=>document.getElementById(id);q('membershipAck377').click(); if(!q('membershipReadiness377').textContent.includes('Demo acknowledgement only'))return false;q('membershipPlan377').value='YEARLY';q('membershipPlan377').dispatchEvent(new Event('change',{bubbles:true}));return !q('membershipAck377').checked&&q('membershipTerms377').textContent.includes('every year'); })()") else { fail("consent did not reset") }
guard yes("(() => { const q=id=>document.getElementById(id);q('membershipPlan377').value='LIFETIME';q('membershipPlan377').dispatchEvent(new Event('change',{bubbles:true}));return q('membershipTerms377').textContent.includes('one-time'); })()") else { fail("lifetime model mismatch") }
guard yes("(() => { const q=id=>document.getElementById(id);q('membershipScenario377').value='canceledTrial';q('membershipScenario377').dispatchEvent(new Event('change',{bubbles:true}));let s=q('membershipStatus377').textContent;if(!s.includes('TRIAL_CANCELED')||!s.includes('Reported trial end')||s.includes('paid-through'))return false;q('membershipScenario377').value='canceledPaid';q('membershipScenario377').dispatchEvent(new Event('change',{bubbles:true}));s=q('membershipStatus377').textContent;return s.includes('Reported paid-through date')&&!s.includes('Reported trial end'); })()") else { fail("trial vs paid status conflated") }
guard yes("document.querySelectorAll('#membershipPreview377 form,#membershipPreview377 a,#membershipPreview377 button').length===0 && document.getElementById('update233').textContent==='Check update'") else { fail("unexpected purchase or updater change") }
guard delegate.bridgeCalls == bridgeBaseline else { fail("unexpected native bridge call during preview") }
guard yes("typeof window.EliteAttributionData === 'undefined'") else { fail("attribution was not lazy independently of membership") }
guard yes("(() => { const s=document.querySelector('#eliteAttribution377 > summary'); if(!s||!s.getClientRects().length)return false;s.click();return true; })()") else { fail("attribution disclosure unreachable after membership") }
waitFor("combined bundled attribution lazy load", condition: { yes("document.querySelectorAll('#eliteAttributionContent377 [data-component]').length===47 && window.EliteAttributionData.entries.length===47") })
guard yes("(() => { const f=document.querySelector('[data-component=freetype] > summary');if(!f)return false;f.click();return true; })()") else { fail("FreeType attribution unavailable") }
waitFor("combined actual FreeType disclosure", condition: { yes("document.querySelectorAll('[data-component=freetype] > details').length>0") })
guard yes("(() => { const n=Array.from(document.querySelectorAll('[data-component=freetype] > details > summary')).find(x=>x.textContent.includes('FTL.TXT'));if(!n)return false;n.click();return true; })()") else { fail("exact FreeType notice unreachable") }
waitFor("combined exact local attribution text/hash", condition: { yes("Array.from(document.querySelectorAll('[data-component=freetype] pre')).some(n=>n.textContent.includes('The FreeType Project LICENSE')) && document.querySelector('[data-component=freetype]').textContent.includes('08c135755dd589039470f1fdbb400daaabaaa50d0b366d19cebff4d22986baa1')") })
guard yes("document.getElementById('membershipStatus377').textContent.includes('Reported paid-through date') && !document.getElementById('membershipPreview377').hidden") else { fail("membership UI lost after attribution") }
guard delegate.bridgeCalls == bridgeBaseline else { fail("bridge called while reviewing membership or attribution") }
print("PASS actual macOS WKWebView using final unsigned iOS app bundled Web: Settings native-only offline preview, plan/consent reset, lifetime separate, trial vs paid dates, no bridge action, updater unchanged. Also lazy attribution 47 entries and exact FreeType text/hash coexist in same local view, no bridge action. No iPhone simulator/device acceptance.")
