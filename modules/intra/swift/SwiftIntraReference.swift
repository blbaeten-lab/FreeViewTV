import Foundation
import EliteOriginalIntra
enum FixtureError:Error {case invalid(String)}
struct Reader {
    let bytes:[UInt8];var index=0
    mutating func byte() throws -> UInt8 {guard index<bytes.count else{throw FixtureError.invalid("truncated")};defer{index+=1};return bytes[index]}
    mutating func u32() throws -> UInt32 {var v:UInt32=0;for _ in 0..<4{v=(v<<8)|UInt32(try byte())};return v}
    mutating func i32() throws -> Int32 {Int32(bitPattern:try u32())}
    mutating func u16() throws -> UInt16 {let a=UInt16(try byte());let b=UInt16(try byte());return (a<<8)|b}
    mutating func s16() throws -> Int32 {Int32(Int16(bitPattern:try u16()))}
}
func run() throws {
    guard CommandLine.arguments.count==2 else{throw FixtureError.invalid("usage")}
    var r=Reader(bytes:Array(try Data(contentsOf:URL(fileURLWithPath:CommandLine.arguments[1]))))
    for v in [UInt8(69),76,77,52]{guard try r.byte()==v else{throw FixtureError.invalid("magic")}}
    let records=try r.u32();guard records==12880 else{throw FixtureError.invalid("record count")}
    var samples:UInt64=0,refs:UInt64=0,digest:UInt64=14695981039346656037,strongBlocks:UInt64=0,strongChanged:UInt64=0
    for record in 0..<records{
        let type=try r.byte(),n=UInt32(try r.byte()),depth=UInt32(try r.byte()),mode=UInt32(try r.byte())
        let luma=UInt32(try r.byte()),strong=UInt32(try r.byte()),r0=try r.byte(),r1=try r.byte()
        let w=try r.u32(),h=try r.u32(),x=try r.i32(),y=try r.i32(),sf=try r.u32(),sc=try r.u32(),nr=try r.u32()
        guard type<=2,[4,8,16,32].contains(n),[8,10].contains(depth),mode<=34,luma<=1,strong<=1,r0==0,r1==0,nr==(type==2 ? 4*n+1 : 0) else{throw FixtureError.invalid("record geometry")}
        let len=Int(2*n+1),count=Int(n*n)
        var ring=[Int32]();for _ in 0..<nr{ring.append(try r.s16())}
        var top=[UInt16](),left=[UInt16](),expected=[UInt16]()
        for _ in 0..<len{top.append(try r.u16())}
        for _ in 0..<len{left.append(try r.u16())}
        for _ in 0..<count{expected.append(try r.u16())}
        if type==2{
            guard w>0,h>0,x>=0,y>=0,UInt64(w)*UInt64(h)<=16777216 else{throw FixtureError.invalid("picture geometry")}
            let pc=Int(UInt64(w)*UInt64(h))
            var pixels=Array(repeating:UInt16.max,count:pc),ready=Array(repeating:UInt8(0),count:pc)
            for i in 0..<Int(nr){
                let rx=i<=Int(2*n) ? Int64(x)-1 : Int64(x)+Int64(i)-2*Int64(n)-1
                let ry=i<Int(2*n) ? Int64(y)+2*Int64(n)-1-Int64(i) : Int64(y)-1
                if ring[i]>=0{
                    guard rx>=0,ry>=0,rx<Int64(w),ry<Int64(h),ring[i]<=Int32((1<<depth)-1) else{throw FixtureError.invalid("available out-of-plane")}
                    let j=Int(ry)*Int(w)+Int(rx);pixels[j]=UInt16(ring[i]);ready[j]=1
                }
            }
            var t=Array(repeating:UInt16(0),count:len),l=Array(repeating:UInt16(0),count:len)
            let s=pixels.withUnsafeBufferPointer{p in
                ready.withUnsafeBufferPointer{rr in
                    t.withUnsafeMutableBufferPointer{tr in
                        l.withUnsafeMutableBufferPointer{lr in
                            elite_hevc_intra_references(p.baseAddress,pc,rr.baseAddress,pc,w,h,x,y,n,depth,tr.baseAddress,len,lr.baseAddress,len)
                        }
                    }
                }
            }
            guard s==0,t==top,l==left else{throw FixtureError.invalid("Swift substitution mismatch \(record)")}
            top=t;left=l;refs += UInt64(len*2)
        }
        var output=Array(repeating:UInt16(0),count:count),stats=elite_intra_stats()
        let status=top.withUnsafeBufferPointer{t in
            left.withUnsafeBufferPointer{l in
                output.withUnsafeMutableBufferPointer{o in
                    if type==0{return elite_hevc_intra_predict(t.baseAddress,len,l.baseAddress,len,n,depth,mode,o.baseAddress,count)}
                    return elite_hevc_intra_predict_filtered(t.baseAddress,len,l.baseAddress,len,n,depth,mode,luma,strong,o.baseAddress,count,&stats)
                }
            }
        }
        guard status==0,output==expected,stats.strong_filtered==sf,stats.strong_changed==sc else{throw FixtureError.invalid("Swift prediction mismatch \(record)")}
        for val in output{digest=(digest^UInt64(val>>8)) &* 1099511628211;digest=(digest^UInt64(val&255)) &* 1099511628211}
        samples+=UInt64(count);strongBlocks+=UInt64(sf);strongChanged+=UInt64(sc)
    }
    guard r.index==r.bytes.count,samples==4379200,refs==104160,strongBlocks==288,strongChanged==6016,digest==0x78358407587f8b0c else{throw FixtureError.invalid("counts/digest")}
    print("PASS Swift direct C intra ABI: \(records) exact records, \(samples) prediction samples, \(refs) reference samples, strong blocks=\(strongBlocks), changed=\(strongChanged), output FNV1a64=\(String(digest,radix:16))")
}
try run()
