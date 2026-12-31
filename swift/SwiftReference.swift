import Foundation
import EliteOriginalMath

// Test only: direct Swift-to-C ABI use, no AVFoundation or application integration.
enum FixtureError: Error { case invalid(String) }
struct Reader {
    let bytes: [UInt8]
    var index: Int = 0
    mutating func byte() throws -> UInt8 {
        guard index < bytes.count else { throw FixtureError.invalid("truncated fixture") }
        defer { index += 1 }
        return bytes[index]
    }
    mutating func u32() throws -> UInt32 {
        var value: UInt32 = 0
        for _ in 0..<4 { value = (value << 8) | UInt32(try byte()) }
        return value
    }
    mutating func s16() throws -> Int32 {
        let a = UInt16(try byte())
        let b = UInt16(try byte())
        return Int32(Int16(bitPattern:(a << 8) | b))
    }
}
func run() throws {
    guard CommandLine.arguments.count == 2 else { throw FixtureError.invalid("usage: swift_reference fixture") }
    let data = try Data(contentsOf: URL(fileURLWithPath: CommandLine.arguments[1]))
    var r = Reader(bytes:Array(data))
    for expected in [UInt8(69),76,77,49] {
        guard try r.byte() == expected else { throw FixtureError.invalid("bad magic") }
    }
    let blocks = try r.u32()
    guard blocks == 3200 else { throw FixtureError.invalid("case count") }
    var samples: UInt64 = 0
    var digest: UInt64 = 14695981039346656037
    for block in 0..<blocks {
        let n = UInt32(try r.byte()), depth = UInt32(try r.byte()), dst = UInt32(try r.byte())
        let mode = try r.byte()
        let count = Int(try r.u32())
        guard [4,8,16,32].contains(n), [8,10].contains(depth), dst <= 1, (dst == 0 || n == 4), mode < 8, count == Int(n*n) else {
            throw FixtureError.invalid("geometry")
        }
        var coeff = [Int32](); coeff.reserveCapacity(count)
        for _ in 0..<count { coeff.append(try r.s16()) }
        var expected = [Int32](); expected.reserveCapacity(count)
        for _ in 0..<count { expected.append(try r.s16()) }
        var output = Array(repeating: Int32(0),count:count)
        let status = coeff.withUnsafeBufferPointer { input in
            output.withUnsafeMutableBufferPointer { result in
                elite_hevc_inverse_transform(input.baseAddress, count, result.baseAddress, count, n, depth, dst)
            }
        }
        guard status == 0, output == expected else { throw FixtureError.invalid("Swift C ABI mismatch at block \(block)") }
        for value in output {
            let word = UInt16(bitPattern:Int16(value))
            digest = (digest ^ UInt64(word >> 8)) &* 1099511628211
            digest = (digest ^ UInt64(word & 255)) &* 1099511628211
        }
        samples += UInt64(count)
    }
    guard r.index == r.bytes.count, samples == 880640, digest == 0x64232c972d9fef84 else { throw FixtureError.invalid("sample/digest/trailing data") }
    print("PASS Swift direct C ABI: \(blocks) exact blocks, \(samples) exact samples, output FNV1a64=\(String(digest,radix:16))")
}
try run()
