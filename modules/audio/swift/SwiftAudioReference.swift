import Foundation
import EliteOriginalAudio
let argv=CommandLine.arguments
precondition(argv.count==2)
let bytes=[UInt8](try Data(contentsOf:URL(fileURLWithPath:argv[1])))
var pos=0
func u32()->UInt32{precondition(pos+4<=bytes.count);let x=(UInt32(bytes[pos])<<24)|(UInt32(bytes[pos+1])<<16)|(UInt32(bytes[pos+2])<<8)|UInt32(bytes[pos+3]);pos+=4;return x}
func u16()->UInt32{precondition(pos+2<=bytes.count);let x=(UInt32(bytes[pos])<<8)|UInt32(bytes[pos+1]);pos+=2;return x}
func blob()->[UInt8]{let n=Int(u32());precondition(pos+n<=bytes.count);let b=Array(bytes[pos..<pos+n]);pos+=n;return b}
var digest:UInt64=14695981039346656037
func eq(_ actual:UInt32,_ expected:UInt32){precondition(actual==expected,"mismatch at \(pos): \(actual) != \(expected)");for k in 0..<4{digest ^= UInt64((actual>>(24-8*k))&255);digest = digest &* 1099511628211}}
precondition(u32()==0x454c4d39)
var records=0,valid=0,malformed=0,total=0,capacity=0,counts=[Int](repeating:0,count:6)
while true{
    let op=u32();if op==UInt32.max{break};records+=1;precondition(op<6);counts[Int(op)]+=1
    let a=u32(),b=u32()
    var coeff=[Int32](),rows=0,bits:UInt32=0,priv=[UInt8]()
    if op==3{rows=Int(u32());for _ in 0..<rows*2{coeff.append(Int32(bitPattern:u32()))}}
    if op>=4{bits=u32();priv=blob()}
    var data=blob();let n=data.count,pn=priv.count
    if data.isEmpty{data.append(0)};if priv.isEmpty{priv.append(0)};if coeff.isEmpty{coeff.append(0)}
    if op==5{var f=elite_audio_acm_format();let c=elite_audio_acm_parse(priv,pn,a,b,bits,&f);eq(UInt32(c),u32())}
    let expected=u32(),length=expected==0 ? Int(u32()):8*1024*1024
    var out=[Int16](repeating:0,count:max(1,length));out[0] = -12345
    var count=99
    func decode(_ cap:Int)->Int32{
        switch op{
        case 0:return elite_audio_pcm(data,n,a,b,&out,cap,&count)
        case 1:return elite_audio_g711(data,n,a,&out,cap,&count)
        case 2:return elite_audio_ima(data,n,a,b,&out,cap,&count)
        case 3:return elite_audio_ms(data,n,a,coeff,rows,&out,cap,&count)
        case 4:return elite_audio_float(data,n,bits,b,&out,cap,&count)
        default:return elite_audio_acm_packet(priv,pn,a,b,bits,data,n,&out,cap,&count)
        }
    }
    let code=decode(length);eq(UInt32(code),expected)
    if code != 0{precondition(count==0);if op != 5{precondition(out[0] == -12345)};malformed+=1;continue}
    valid+=1;eq(UInt32(count),UInt32(length));total+=count
    for i in 0..<count{eq(UInt32(UInt16(bitPattern:out[i])),u16())}
    if count>0{let cap=count-1;count=99;out[0] = -12345;precondition(decode(cap)==3&&count==0&&out[0] == -12345);capacity+=1}
}
precondition(pos==bytes.count)
print("records=\(records) valid=\(valid) malformed=\(malformed) PCM=\(counts[0]) G711=\(counts[1]) IMA=\(counts[2]) MS=\(counts[3]) float=\(counts[4]) ACM=\(counts[5]) samples=\(total) capacity=\(capacity) output FNV1a64=\(String(format:"%016llx",digest))")
