import Foundation
import EliteOriginalMatroska
let args=CommandLine.arguments
precondition(args.count==2)
let bytes=[UInt8](try Data(contentsOf:URL(fileURLWithPath:args[1])))
var position=0
func u32()->UInt32{
    precondition(position+4<=bytes.count)
    let x=(UInt32(bytes[position])<<24)|(UInt32(bytes[position+1])<<16)|(UInt32(bytes[position+2])<<8)|UInt32(bytes[position+3])
    position+=4;return x
}
func u64()->UInt64 {let hi=u32();return (UInt64(hi)<<32)|UInt64(u32())}
var digest:UInt64=14695981039346656037
func eq(_ actual:UInt64,_ expected:UInt64){
    precondition(actual==expected,"mismatch at \(position): \(actual) != \(expected)")
    for k in 0..<8{digest ^= (actual >> (56-8*k)) & 255;digest = digest &* 1099511628211}
}
func take(_ n:Int)->[UInt8]{
    precondition(n>=0 && position+n<=bytes.count)
    let a=Array(bytes[position..<position+n]);position+=n;return a
}
func compare(_ a:[UInt8]){let b=take(a.count);for i in a.indices{eq(UInt64(a[i]),UInt64(b[i]))}}
func hash(_ a:ArraySlice<UInt8>)->UInt64{var h:UInt64=14695981039346656037;for b in a{h ^= UInt64(b);h = h &* 1099511628211};return h}
let seek:[Int64]=[Int64.min,-10000000,-1,0,1,10,1000000,40000000,1000000000,Int64.max]
precondition(u32()==0x454c4d35)
var records=0,valid=0,malformed=0,total=0,capacity=0
while true{
    let n=u32();if n==UInt32.max{break}
    records+=1
    var data=take(Int(n));if data.isEmpty{data.append(0)}
    let expected=u32(),pcap=min(Int(n),1000000)
    var tracks=[elite_mkv_track](repeating:elite_mkv_track(),count:64)
    var packets=[elite_mkv_packet](repeating:elite_mkv_packet(),count:max(pcap,1))
    var tc=99,pc=99
    let code=elite_mkv_index(data,Int(n),&tracks,64,&packets,pcap,&tc,&pc)
    eq(UInt64(code),UInt64(expected))
    if code != 0 {precondition(tc==0 && pc==0);malformed+=1;continue}
    valid+=1;eq(UInt64(tc),UInt64(u32()));eq(UInt64(pc),UInt64(u32()));total+=pc
    for i in 0..<tc {
        var t=tracks[i]
        eq(t.id,u64());eq(t.type,u64());eq(t.default_duration_ns,u64())
        eq(UInt64(t.sample_rate),UInt64(u32()));eq(UInt64(t.channels),UInt64(u32()));eq(UInt64(t.bit_depth),UInt64(u32()))
        eq(UInt64(t.codec_size),UInt64(u32()))
        let codecCount=Int(t.codec_size)
        let codec=withUnsafeBytes(of:&t.codec_utf8){Array($0.prefix(codecCount))}
        compare(codec)
        eq(UInt64(t.private_size),UInt64(u32()))
        let start=Int(t.private_offset),size=Int(t.private_size)
        precondition(start<=Int(n) && size<=Int(n)-start);compare(Array(data[start..<start+size]))
        eq(UInt64(t.packet_count),UInt64(u32()))
        var count=0
        for j in 0..<pc where packets[j].track_index==UInt32(i){
            let p=packets[j];count+=1
            eq(p.offset,u64());eq(UInt64(bitPattern:p.pts_ns),u64());eq(UInt64(p.size),UInt64(u32()));eq(UInt64(p.key),UInt64(u32()))
            let off=Int(p.offset),len=Int(p.size)
            precondition(off<=Int(n) && len<=Int(n)-off)
            eq(hash(data[off..<off+len]),u64())
        }
        eq(UInt64(count),UInt64(t.packet_count))
        for time in seek{
            let got=elite_mkv_seek(packets,pc,UInt32(i),time),e=u32()
            eq(UInt64(bitPattern:got),e==UInt32.max ? UInt64.max:UInt64(e))
        }
    }
    var a=99,b=99
    precondition(elite_mkv_index(data,Int(n),&tracks,tc-1,&packets,pcap,&a,&b)==2 && a==0 && b==0);capacity+=1
    if pc>0 {a=99;b=99;precondition(elite_mkv_index(data,Int(n),&tracks,64,&packets,pc-1,&a,&b)==2 && a==0 && b==0);capacity+=1}
}
precondition(position==bytes.count)
print("records=\(records) valid=\(valid) malformed=\(malformed) packets=\(total) capacity=\(capacity) output FNV1a64=\(String(format:"%016llx",digest))")
