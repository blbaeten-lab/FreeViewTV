import Foundation
import EliteOriginalLoopfilter
enum FixtureError:Error { case invalid(String) }
struct Reader {
    let bytes:[UInt8];var index=0
    mutating func byte() throws -> UInt8 {guard index<bytes.count else{throw FixtureError.invalid("truncated")};defer{index+=1};return bytes[index]}
    mutating func u32() throws -> UInt32 {var v:UInt32=0;for _ in 0..<4{v=(v<<8)|UInt32(try byte())};return v}
    mutating func u16() throws -> UInt16 {let a=UInt16(try byte());let b=UInt16(try byte());return (a<<8)|b}
    mutating func i32() throws -> Int32 {Int32(bitPattern:try u32())}
}
func run() throws {
    guard CommandLine.arguments.count==2 else{throw FixtureError.invalid("usage")}
    var r=Reader(bytes:Array(try Data(contentsOf:URL(fileURLWithPath:CommandLine.arguments[1]))))
    for v in [UInt8(69),76,77,51]{guard try r.byte()==v else{throw FixtureError.invalid("magic")}}
    let records=try r.u32();guard records==7742 else{throw FixtureError.invalid("record count")}
    var samples:UInt64=0, digest:UInt64=14695981039346656037
    for record in 0..<records{
        let op=try r.byte(),depth=UInt32(try r.byte()),block=UInt32(try r.byte()),reserved=try r.byte()
        let w=try r.u32(),h=try r.u32(),beta=try r.u32(),tc=try r.u32(),expectedChanged=try r.u32(),pc=Int(try r.u32())
        guard op<4,[8,10].contains(depth),w>0,h>0,UInt64(w)*UInt64(h)<=2100000,pc<=2100000,reserved==0 else{throw FixtureError.invalid("record geometry")}
        var params=[elite_sao_params]();params.reserveCapacity(pc)
        for _ in 0..<pc{
            var p=elite_sao_params();p.type=try r.u32();p.position=try r.u32();p.offset0=try r.i32();p.offset1=try r.i32();p.offset2=try r.i32();p.offset3=try r.i32();params.append(p)
        }
        let n=Int(try r.u32());guard n==Int(UInt64(w)*UInt64(h)) else{throw FixtureError.invalid("sample count")}
        var source=[UInt16](),expected=[UInt16]();source.reserveCapacity(n);expected.reserveCapacity(n)
        for _ in 0..<n{source.append(try r.u16())};for _ in 0..<n{expected.append(try r.u16())}
        var actual=Array(repeating:UInt16(0),count:n),changed=UInt32.max
        let status=source.withUnsafeBufferPointer{input in
            actual.withUnsafeMutableBufferPointer{output in
                if op==0 || op==1{
                    return params.withUnsafeBufferPointer{p in
                        if op==0{return elite_hevc_sao_plane(input.baseAddress,n,output.baseAddress,n,w,h,depth,p.baseAddress,nil,0,&changed)}
                        return elite_hevc_sao_grid(input.baseAddress,n,output.baseAddress,n,w,h,depth,block,p.baseAddress,pc,nil,0,&changed)
                    }
                }
                if op==2{return elite_hevc_deblock_luma_edge(input.baseAddress,n,output.baseAddress,n,depth,beta,tc,&changed)}
                return elite_hevc_deblock_chroma_edge(input.baseAddress,n,output.baseAddress,n,depth,tc,&changed)
            }
        }
        guard status==0,actual==expected,changed==expectedChanged else{throw FixtureError.invalid("ABI mismatch record \(record)")}
        for val in actual{digest=(digest^UInt64(val>>8)) &* 1099511628211;digest=(digest^UInt64(val&255)) &* 1099511628211}
        samples += UInt64(n)
    }
    guard r.index==r.bytes.count,samples==1267848,digest==0x395c59dc15925f45 else{throw FixtureError.invalid("count/digest")}
    print("PASS Swift direct C loopfilter ABI: \(records) exact records, \(samples) exact samples, output FNV1a64=\(String(digest,radix:16))")
}
try run()
