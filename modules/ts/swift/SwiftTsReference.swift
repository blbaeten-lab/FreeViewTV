import Foundation
import EliteOriginalTs
let args=CommandLine.arguments
precondition(args.count==2)
let bytes=[UInt8](try Data(contentsOf:URL(fileURLWithPath:args[1])))
var position=0
func u32()->UInt32{precondition(position+4<=bytes.count);let x=(UInt32(bytes[position])<<24)|(UInt32(bytes[position+1])<<16)|(UInt32(bytes[position+2])<<8)|UInt32(bytes[position+3]);position+=4;return x}
func u64()->UInt64{let hi=u32();return (UInt64(hi)<<32)|UInt64(u32())}
var digest:UInt64=14695981039346656037
func eq(_ actual:UInt64,_ expected:UInt64){precondition(actual==expected,"mismatch at \(position): \(actual) != \(expected)");for k in 0..<8{digest ^= (actual >> (56-8*k)) & 255;digest = digest &* 1099511628211}}
func take(_ n:Int)->[UInt8]{precondition(n>=0&&position+n<=bytes.count);let a=Array(bytes[position..<position+n]);position+=n;return a}
func hash(_ a:ArraySlice<UInt8>)->UInt64{var h:UInt64=14695981039346656037;for b in a{h ^= UInt64(b);h = h &* 1099511628211};return h}
precondition(u32()==0x454c4d36)
var records=0,valid=0,malformed=0,total=0,payloadBytes=0,headers=0,capacity=0
while true{
    let n=u32();if n==UInt32.max{break}
    records+=1;var data=take(Int(n));if data.isEmpty{data.append(0)}
    let attempts=u32()
    for _ in 0..<attempts{
        let off=u32(),expected=u32();var h=elite_ts_header();h.payload_offset = -99
        let code=elite_ts_packet_header(data,Int(n),Int(off),&h)
        eq(UInt64(code),UInt64(expected));headers+=1
        if code==0{eq(UInt64(h.pid),UInt64(u32()));eq(UInt64(h.continuity),UInt64(u32()));eq(UInt64(h.start),UInt64(u32()));eq(UInt64(bitPattern:h.payload_offset),u64())}
        else{precondition(h.payload_offset == -99)}
    }
    let expected=u32(),pcap=Int(n)/188
    var streams=[elite_ts_stream](repeating:elite_ts_stream(),count:8192)
    var packets=[elite_ts_pes](repeating:elite_ts_pes(),count:max(1,pcap))
    var arena=[UInt8](repeating:0,count:max(1,Int(n)))
    var sc=99,pc=99,used=99
    let code=elite_ts_demux(data,Int(n),&streams,8192,&packets,pcap,&arena,Int(n),&sc,&pc,&used)
    eq(UInt64(code),UInt64(expected))
    if code != 0{precondition(sc==0&&pc==0&&used==0);malformed+=1;continue}
    valid+=1;eq(UInt64(sc),UInt64(u32()))
    for i in 0..<sc{eq(UInt64(streams[i].pid),UInt64(u32()));eq(UInt64(streams[i].stream_type),UInt64(u32()))}
    eq(UInt64(pc),UInt64(u32()));total+=pc
    var at=0
    for i in 0..<pc{
        let p=packets[i]
        eq(UInt64(p.pid),UInt64(u32()));eq(UInt64(p.stream_type),UInt64(u32()));eq(UInt64(bitPattern:p.pts90k),u64());eq(UInt64(p.finish_phase),UInt64(u32()));eq(UInt64(p.size),UInt64(u32()))
        let len=Int(p.size);precondition(Int(p.payload_offset)==at&&len<=used-at)
        eq(hash(arena[at..<at+len]),u64());at+=len;payloadBytes+=len
    }
    precondition(at==used)
    var a=99,b=99,c=99
    if sc>0{precondition(elite_ts_demux(data,Int(n),&streams,sc-1,&packets,pcap,&arena,Int(n),&a,&b,&c)==2&&a==0&&b==0&&c==0);capacity+=1}
    if pc>0{a=99;b=99;c=99;precondition(elite_ts_demux(data,Int(n),&streams,8192,&packets,pc-1,&arena,Int(n),&a,&b,&c)==2&&a==0&&b==0&&c==0);capacity+=1}
    if used>0{a=99;b=99;c=99;precondition(elite_ts_demux(data,Int(n),&streams,8192,&packets,pcap,&arena,used-1,&a,&b,&c)==2&&a==0&&b==0&&c==0);capacity+=1}
}
precondition(position==bytes.count)
print("records=\(records) valid=\(valid) malformed=\(malformed) PES=\(total) bytes=\(payloadBytes) headers=\(headers) capacity=\(capacity) output FNV1a64=\(String(format:"%016llx",digest))")
