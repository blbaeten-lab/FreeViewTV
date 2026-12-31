import Foundation
import EliteOriginalFlac
let args=CommandLine.arguments
precondition(args.count==2)
let bytes=[UInt8](try Data(contentsOf:URL(fileURLWithPath:args[1])))
var pos=0
func u32()->UInt32{precondition(pos+4<=bytes.count);let x=(UInt32(bytes[pos])<<24)|(UInt32(bytes[pos+1])<<16)|(UInt32(bytes[pos+2])<<8)|UInt32(bytes[pos+3]);pos+=4;return x}
func take(_ n:Int)->[UInt8]{precondition(n>=0&&pos+n<=bytes.count);let b=Array(bytes[pos..<pos+n]);pos+=n;return b}
var digest:UInt64=14695981039346656037
func eq(_ actual:UInt32,_ expected:UInt32){precondition(actual==expected,"mismatch at \(pos): \(actual) != \(expected)");for k in 0..<4{digest ^= UInt64((actual>>(24-8*k))&255);digest = digest &* 1099511628211}}
precondition(u32()==0x454c4d37)
var records=0,valid=0,malformed=0,total=0,capacity=0
while true{
    let privLen=u32();if privLen==UInt32.max{break}
    records+=1;var priv=take(Int(privLen));if priv.isEmpty{priv.append(0)}
    let frameLen=u32();var frame=take(Int(frameLen));if frame.isEmpty{frame.append(0)}
    let expected=u32()
    var rate:UInt32=0,channels:UInt32=0,depth:UInt32=0,n=65535*8
    if expected==0 {rate=u32();channels=u32();depth=u32();n=Int(u32())}
    var output=[Int32](repeating:0,count:n)
    output[0]=987654321
    var info=elite_flac_info(sample_rate:99,channels:99,bits:99,block_samples:99)
    var count=99
    let code=elite_flac_decode_frame(priv,Int(privLen),frame,Int(frameLen),&output,n,&info,&count)
    eq(UInt32(code),expected)
    if code != 0 {precondition(count==0&&info.sample_rate==99&&output[0]==987654321);malformed+=1;continue}
    valid+=1;eq(info.sample_rate,rate);eq(info.channels,channels);eq(info.bits,depth);eq(UInt32(count),UInt32(n))
    precondition(count==Int(info.channels*info.block_samples));total+=n
    for i in 0..<n {eq(UInt32(bitPattern:output[i]),u32())}
    count=99;info.sample_rate=99;output[0]=987654321
    precondition(elite_flac_decode_frame(priv,Int(privLen),frame,Int(frameLen),&output,n-1,&info,&count)==2&&count==0&&info.sample_rate==99&&output[0]==987654321);capacity+=1
}
precondition(pos==bytes.count)
print("records=\(records) valid=\(valid) malformed=\(malformed) samples=\(total) capacity=\(capacity) output FNV1a64=\(String(format:"%016llx",digest))")
