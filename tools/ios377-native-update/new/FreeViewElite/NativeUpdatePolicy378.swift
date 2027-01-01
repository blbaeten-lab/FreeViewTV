import Foundation

// Native version and update destination: no network manifest or arbitrary web URL.
enum NativeUpdatePolicy378 {
    static func build(_ raw: String?) -> String {
        guard let raw = raw, raw.range(of: "^[0-9]{1,9}(\\.[0-9]{1,9}){0,2}\\z", options: .regularExpression) != nil else { return "" }
        return raw
    }
    static func destination(isMainFrame: Bool, requestURL: URL?, bundledIndex: URL?, action: String?) -> URL? {
        guard isMainFrame, let request = requestURL, request.isFileURL,
              let bundled = bundledIndex, bundled.isFileURL,
              request.standardizedFileURL == bundled.standardizedFileURL,
              action == "openTestFlight" else { return nil }
        return URL(string: "itms-beta://")
    }
}
