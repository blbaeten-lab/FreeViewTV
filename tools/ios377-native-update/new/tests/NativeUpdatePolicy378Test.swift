import Foundation
@main struct NativeUpdatePolicy378Test {
    static func main() {
        let bundled = URL(fileURLWithPath: "/example/Elite.app/Web/index.html")
        precondition(NativeUpdatePolicy378.build("274") == "274")
        precondition(NativeUpdatePolicy378.build("377") == "377")
        precondition(NativeUpdatePolicy378.build("1.2.3") == "1.2.3")
        for bad in ["", "377';alert(1)", "abc", "1.2.3.4", "1234567890", "377\n"] {
            precondition(NativeUpdatePolicy378.build(bad).isEmpty)
        }
        precondition(NativeUpdatePolicy378.build(nil).isEmpty)
        let accepted = NativeUpdatePolicy378.destination(isMainFrame: true, requestURL: bundled, bundledIndex: bundled, action: "openTestFlight")
        precondition(accepted?.scheme == "itms-beta")
        precondition(NativeUpdatePolicy378.destination(isMainFrame: false, requestURL: bundled, bundledIndex: bundled, action: "openTestFlight") == nil)
        for wrong in [URL(string: "https://example.invalid/index.html")!, URL(fileURLWithPath: "/example/Elite.app/Web/other.html")] {
            precondition(NativeUpdatePolicy378.destination(isMainFrame: true, requestURL: wrong, bundledIndex: bundled, action: "openTestFlight") == nil)
        }
        precondition(NativeUpdatePolicy378.destination(isMainFrame: true, requestURL: bundled, bundledIndex: bundled, action: "https://example.invalid") == nil)
        print("Native TestFlight policy passed")
    }
}
