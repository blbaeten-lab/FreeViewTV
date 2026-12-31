import Foundation
import EliteOriginalMotion
enum FixtureError:Error { case invalid(String) }
struct Reader {
    let bytes:[UInt8]; var index=0
    mutating func byte() throws -> UInt8 {
        guard index < bytes.count else { throw FixtureError.invalid("truncated") }
        defer{index += 1};return bytes[index]
    }
    mutating func u32() throws -> UInt32 { var v:UInt32=0;for _ in 0..<4 {v=(v<<8)|UInt32(try byte())};return v }
    mutating func u16() throws -> UInt16 { let a=UInt16(try byte());let b=UInt16(try byte());return (a<<8)|b }
    mutating func i32() throws -> Int32 { Int32(bitPattern:try u32()) }
}
struct Plane {
    let samples:[UInt16];let width:UInt32;let height:UInt32;let depth:UInt32
    func cPlane(_ ptr:UnsafeBufferPointer<UInt16>) -> elite_motion_plane {
        var p=elite_motion_plane()
        p.samples=ptr.baseAddress;p.sample_count=ptr.count;p.width=width;p.height=height;p.depth=depth
        return p
    }
}
func invoke(_ op:UInt8,_ a:Plane,_ b:Plane?,_ w:UInt32,_ h:UInt32,_ chroma:UInt32,_ denom:UInt32,_ v:[Int32],_ output:inout [UInt16]) -> Int32 {
    let count=output.count
    return a.samples.withUnsafeBufferPointer { aptr in
        var pa=a.cPlane(aptr)
        return output.withUnsafeMutableBufferPointer { out in
            if op==0 {
                return elite_hevc_motion_predict(&pa,v[0],v[1],v[2],v[3],w,h,chroma,out.baseAddress,count)
            }
            if let pbArray=b {
                return pbArray.samples.withUnsafeBufferPointer { bptr in
                    var pb=pbArray.cPlane(bptr)
                    if op==1 {
                        return elite_hevc_motion_bipredict(&pa,&pb,v[0],v[1],v[2],v[3],v[4],v[5],w,h,chroma,out.baseAddress,count)
                    }
                    return elite_hevc_motion_weighted(&pa,&pb,v[0],v[1],v[2],v[3],v[4],v[5],w,h,chroma,denom,v[6],v[7],v[8],v[9],out.baseAddress,count)
                }
            }
            return elite_hevc_motion_weighted(&pa,nil,v[0],v[1],v[2],v[3],v[4],v[5],w,h,chroma,denom,v[6],v[7],v[8],v[9],out.baseAddress,count)
        }
    }
}
func run() throws {
    guard CommandLine.arguments.count==2 else {throw FixtureError.invalid("usage")}
    var r=Reader(bytes:Array(try Data(contentsOf:URL(fileURLWithPath:CommandLine.arguments[1]))))
    for expected in [UInt8(69),76,77,50] {guard try r.byte()==expected else{throw FixtureError.invalid("magic")}}
    let planeCount=try r.u32();guard planeCount==12 else{throw FixtureError.invalid("plane count")}
    var planes=[Plane]()
    for _ in 0..<planeCount {
        let d=try r.u32(),w=try r.u32(),h=try r.u32(),n=try r.u32()
        guard [8,10].contains(d),w>0,h>0,w<=100,h<=100,n==w*h else{throw FixtureError.invalid("plane geometry")}
        var data=[UInt16]();data.reserveCapacity(Int(n));for _ in 0..<n{let v=try r.u16();guard UInt32(v)<(1<<d) else{throw FixtureError.invalid("plane range")};data.append(v)}
        planes.append(Plane(samples:data,width:w,height:h,depth:d))
    }
    let count=try r.u32();guard count==80064 else{throw FixtureError.invalid("block count")}
    var samples:UInt64=0, digest:UInt64=14695981039346656037
    for block in 0..<count {
        let op=try r.byte(),c=UInt32(try r.byte()),ai=Int(try r.byte()),bi=Int(try r.byte())
        let w=UInt32(try r.byte()),h=UInt32(try r.byte()),denom=UInt32(try r.byte()),reserved=try r.byte()
        var v=[Int32]();for _ in 0..<10{v.append(try r.i32())}
        let n=Int(try r.u32())
        guard op<4,c<=1,ai<planes.count,((op==0||op==2) ? bi==255 : bi<planes.count),w>0,h>0,w<=64,h<=64,n==Int(w*h),denom<=7,reserved==0 else{throw FixtureError.invalid("block geometry")}
        var expected=[UInt16]();expected.reserveCapacity(n);for _ in 0..<n{expected.append(try r.u16())}
        var actual=Array(repeating:UInt16(0),count:n)
        let status=invoke(op,planes[ai],bi==255 ? nil : planes[bi],w,h,c,denom,v,&actual)
        guard status==0,actual==expected else{throw FixtureError.invalid("Swift C ABI mismatch block \(block)")}
        for val in actual {
            digest=(digest^UInt64(val>>8)) &* 1099511628211
            digest=(digest^UInt64(val&255)) &* 1099511628211
        }
        samples += UInt64(n)
    }
    guard r.index==r.bytes.count,samples==375825,digest==0x6b0d4ff332b21afd else{throw FixtureError.invalid("count/digest")}
    print("PASS Swift direct C motion ABI: \(count) exact blocks, \(samples) exact samples, output FNV1a64=\(String(digest,radix:16))")
}
try run()
