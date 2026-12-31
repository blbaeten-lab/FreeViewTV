import Foundation
import EliteOriginalCabac
let args=CommandLine.arguments
precondition(args.count==2)
let bytes=[UInt8](try Data(contentsOf: URL(fileURLWithPath:args[1])))
var pos=0
func read()->Int32 {
    precondition(pos+4<=bytes.count)
    let u=(UInt32(bytes[pos])<<24)|(UInt32(bytes[pos+1])<<16)|(UInt32(bytes[pos+2])<<8)|UInt32(bytes[pos+3])
    pos+=4
    return Int32(bitPattern:u)
}
var digest:UInt64=14695981039346656037
func eq(_ actual:Int32,_ expected:Int32){
    precondition(actual==expected,"CABAC mismatch at byte \(pos): \(actual) != \(expected)")
    let u=UInt32(bitPattern:actual)
    for k in 0..<4 {digest ^= UInt64((u >> (24-8*k)) & 255);digest = digest &* 1099511628211}
}
precondition(read()==0x454c4331)
let sequences=read()
precondition(sequences==66562)
var operations=0
var state=elite_cabac()
var context=elite_cabac_context()
for _ in 0..<sequences {
    let length=Int(read())
    precondition(length>=0 && length<=128 && pos+length<=bytes.count)
    var payload=Array(bytes[pos..<pos+length])
    pos+=length
    let initialState=read(),initialMps=read(),expected=read(),count=read()
    precondition(elite_cabac_init_context(&context,initialState,initialMps)==0)
    // Keep a non-null buffer even on the invalid zero-length input; pointer is borrowed only during this closure.
    if payload.isEmpty {payload.append(0)}
    payload.withUnsafeBufferPointer { p in
        let reset=elite_cabac_reset(&state,p.baseAddress,length)
        eq(reset,expected)
        if reset != 0 {precondition(count==0);return}
        precondition(state.pos==9 && state.range==510)
        for _ in 0..<count {
            let op=read()
            var out:Int32 = -99
            let code:Int32
            switch op {
            case 0: code=elite_cabac_decision(&state,&context,&out)
            case 1: code=elite_cabac_bypass(&state,&out)
            case 2: code=elite_cabac_terminate(&state,&out)
            default: fatalError("invalid operation")
            }
            eq(code,read());eq(out,read());eq(Int32(state.pos),read());eq(Int32(state.range),read());eq(Int32(state.offset),read());eq(state.ended,read());eq(state.failed,read());eq(context.state,read());eq(context.mps,read())
            operations+=1
        }
    }
}
let mn=read()
precondition(mn==851968)
for _ in 0..<mn{
    let m=read(),n=read(),q=read()
    precondition(elite_cabac_init_mn(&context,m,n,q)==0)
    eq(context.state,read());eq(context.mps,read())
}
precondition(pos==bytes.count)
print("sequences=\(sequences) operations=\(operations) mn=\(mn) output FNV1a64=\(String(format:"%016llx",digest))")
