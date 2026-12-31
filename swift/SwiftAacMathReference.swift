import Foundation
import EliteOriginalAacMath
let args=CommandLine.arguments
precondition(args.count==2)
let bytes=[UInt8](try Data(contentsOf:URL(fileURLWithPath:args[1])))
var pos=0
func u32()->UInt32{precondition(pos+4<=bytes.count);let x=(UInt32(bytes[pos])<<24)|(UInt32(bytes[pos+1])<<16)|(UInt32(bytes[pos+2])<<8)|UInt32(bytes[pos+3]);pos+=4;return x}
func u64()->UInt64{let a=u32();return (UInt64(a)<<32)|UInt64(u32())}
func i32()->Int32{Int32(bitPattern:u32())}
func d64()->Double{Double(bitPattern:u64())}
func doubles()->[Double]{let n=Int(u32());precondition(n<=2050);return (0..<n).map{_ in d64()}}
func ints()->[Int32]{let n=Int(u32());precondition(n<=1025);return (0..<n).map{_ in i32()}}
var records=0,valid=0,bad=0,steps=0,values=0,exact=0,integerValues=0
var maxAbs=0.0,maxScaled=0.0,digest:UInt64=14695981039346656037
func mix(_ x:UInt32){for k in 0..<4{digest ^= UInt64((x>>(24-8*k))&255);digest = digest &* 1099511628211}}
func near(_ a:Double,_ b:Double){
    precondition(a.isFinite&&b.isFinite)
    let err=abs(a-b),limit=2e-10+2e-11*max(abs(a),abs(b))
    precondition(err<=limit,"floating mismatch \(a) \(b) limit \(limit)")
    maxAbs=max(maxAbs,err);maxScaled=max(maxScaled,err/limit);if a.bitPattern==b.bitPattern{exact+=1};values+=1
}
func result(_ code:Int32,_ out:[Double],_ n:Int){
    let e=u32();precondition(UInt32(code)==e);mix(e)
    if code != 0 {bad+=1;return}
    valid+=1;precondition(Int(u32())==n);mix(UInt32(n));for i in 0..<n{near(out[i],d64())}
}
func pulseResult(_ code:Int32,_ out:[Int32],_ n:Int){
    let e=u32();precondition(UInt32(code)==e);mix(e)
    if code != 0 {bad+=1;return}
    valid+=1;precondition(Int(u32())==n);mix(UInt32(n));for i in 0..<n{let x=i32();precondition(out[i]==x);mix(UInt32(bitPattern:x));integerValues+=1}
}
precondition(u32()==0x454c4d40)
while true{
    let op=u32();if op==UInt32.max{break};records+=1;mix(op)
    var out=[Double](repeating:0,count:2050)
    switch op{
    case 0:let q=i32(),s=i32();var x=0.0;let c=elite_aac_inverse_quantize(q,s,&x);out[0]=x;result(c,out,1)
    case 1:
        var a=doubles();let count=a.count,off=Int(u32()),n=u32();if a.isEmpty{a.append(0)}
        let c=elite_aac_imdct(a,count,off,n,&out,2050);result(c,out,Int(n)*2)
    case 2:
        let num=u32();var state:OpaquePointer?=nil;precondition(elite_aac_synthesis_create(&state)==0)
        for _ in 0..<num{
            let seq=i32();if seq == -1{precondition(elite_aac_synthesis_reset(state)==0);continue}
            let shape=u32();var a=doubles();let count=a.count;if a.isEmpty{a.append(0)};steps+=1
            let c=elite_aac_synthesize(state,a,count,UInt32(bitPattern:seq),shape,&out,2050);result(c,out,1024)
        }
        elite_aac_synthesis_destroy(state)
    case 3:
        let q=ints(),n=Int(u32());var p=[elite_aac_pulse]();for _ in 0..<n{p.append(elite_aac_pulse(position:i32(),amplitude:i32()))}
        var outInt=[Int32](repeating:0,count:1024)
        let c=elite_aac_pulses(q,q.count,p,n,&outInt,1024);pulseResult(c,outInt,1024)
    case 4:
        let q=ints(),offsets=ints(),scales=ints()
        let c=elite_aac_dequantize(q,q.count,offsets,offsets.count,scales,scales.count,&out,2050);result(c,out,q.count)
    case 5:
        let res=u32(),a=ints();let c=elite_aac_lpc(res,a,a.count,&out,2050);result(c,out,a.count)
    case 6:
        let a=doubles(),start=Int(u32()),end=Int(u32()),reverse=u32(),res=u32(),idx=ints()
        let c=elite_aac_tns(a,a.count,start,end,reverse,res,idx,idx.count,&out,2050);result(c,out,a.count)
    case 7:
        let a=doubles(),b=doubles(),n=Int(u32());var mask=[UInt8]();for _ in 0..<n{mask.append(UInt8(u32()))}
        var other=[Double](repeating:0,count:1024)
        let c:Int32
        if a.count != b.count || a.count != n{c=1}
        else{c=elite_aac_mid_side(a,b,mask,n,&out,&other,2050)}
        if c==0{for j in 0..<n{out[n+j]=other[j]}}
        result(c,out,2*n)
    default:fatalError("unknown record")
    }
}
precondition(pos==bytes.count)
print("records=\(records) synthesis_steps=\(steps) valid=\(valid) malformed=\(bad) float_values=\(values) bit_exact=\(exact) integer_values=\(integerValues) max_abs=\(maxAbs) max_tolerance_fraction=\(maxScaled) structural_FNV=\(String(format:"%016llx",digest))")
