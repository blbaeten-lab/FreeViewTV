import Foundation
import EliteOriginalAac
let argv=CommandLine.arguments
precondition(argv.count==2)
let bytes=[UInt8](try Data(contentsOf:URL(fileURLWithPath:argv[1])))
var pos=0
func u32()->UInt32{precondition(pos+4<=bytes.count);let x=(UInt32(bytes[pos])<<24)|(UInt32(bytes[pos+1])<<16)|(UInt32(bytes[pos+2])<<8)|UInt32(bytes[pos+3]);pos+=4;return x}
func u64()->UInt64{let h=u32();return (UInt64(h)<<32)|UInt64(u32())}
func i32()->Int32{Int32(bitPattern:u32())}
func i64()->Int64{Int64(bitPattern:u64())}
func byte()->UInt8{precondition(pos<bytes.count);let x=bytes[pos];pos+=1;return x}
func blob()->[UInt8]{let n=Int(u32());precondition(pos+n<=bytes.count);let b=Array(bytes[pos..<pos+n]);pos+=n;return b}
var digest:UInt64=14695981039346656037
func eq(_ actual:UInt64,_ expected:UInt64){precondition(actual==expected,"mismatch at \(pos): \(actual) != \(expected)");for k in 0..<8{digest ^= (actual>>(56-8*k))&255;digest = digest &* 1099511628211}}
func eu(_ actual:UInt32){eq(UInt64(actual),UInt64(u32()))}
func ei(_ actual:Int32){eu(UInt32(bitPattern:actual))}
func hash(_ a:ArraySlice<UInt8>)->UInt64{var h:UInt64=14695981039346656037;for b in a{h ^= UInt64(b);h = h &* 1099511628211};return h}
var records=0,counts=[Int](repeating:0,count:6),values=0,units=0,capacity=0
func cfg(_ c:elite_aac_config){eu(c.sample_rate);eu(c.channels);eu(c.frequency_index);eu(c.channel_config);var x=c,a=[UInt8](repeating:0,count:2);precondition(elite_aac_config_bytes(&x,&a)==0);for b in a{eq(UInt64(b),UInt64(byte()))}}
func vals(_ a:[Int32],_ n:Int){for j in 0..<n{ei(a[j]);values+=1}}
func transport(_ op:UInt32){
    var c=elite_aac_config()
    if op==0{var data=blob();let n=data.count;if data.isEmpty{data.append(0)};let code=elite_aac_config_parse(data,n,&c);eu(UInt32(code));if code==0{cfg(c)};return}
    if op==1{
        var data=blob();let n=data.count;if data.isEmpty{data.append(0)}
        let start=i64();var list=[elite_aac_unit](repeating:elite_aac_unit(),count:4096),count=99
        let code=elite_aac_adts(data,n,start,&list,4096,&count);eu(UInt32(code))
        if code==0{
            eq(UInt64(count),UInt64(u32()))
            for i in 0..<count{let a=list[i];cfg(a.config);eq(UInt64(bitPattern:a.pts_us),u64());eq(a.payload_offset,u64());eu(a.payload_size);let off=Int(a.payload_offset),len=Int(a.payload_size);precondition(off<=n&&len<=n-off);eq(hash(data[off..<off+len]),u64());units+=1}
            var check=99;precondition(count>0&&elite_aac_adts(data,n,start,&list,count-1,&check)==3&&check==0);capacity+=1
        }else{precondition(count==0)}
        return
    }
    let fi=u32(),ch=u32();var data=blob();let n=data.count;if data.isEmpty{data.append(0)};let pts=i64()
    let asc:[UInt8]=[UInt8(16|(fi>>1)),UInt8(((fi&1)<<7)|(ch<<3))]
    var code=elite_aac_config_parse(asc,2,&c),a=elite_aac_unit()
    if code==0{code=elite_aac_raw_unit(&c,data,n,pts,&a)}
    eu(UInt32(code));if code==0{cfg(a.config);eq(UInt64(bitPattern:a.pts_us),u64());eu(a.payload_size);eq(hash(data[0..<n]),u64());precondition(a.payload_offset==0)}
}
func entropy(){
    let count=Int(u32());var codes=[Int32](),lengths=[Int32](),symbols=[Int32]()
    for _ in 0..<count{codes.append(i32());lengths.append(i32());symbols.append(i32())}
    if count==0{codes.append(0);lengths.append(0);symbols.append(0)}
    var book:OpaquePointer?=nil
    let bookCode=elite_aac_book_create(codes,lengths,symbols,count,&book);eu(UInt32(bookCode))
    if bookCode != 0{precondition(book==nil);return}
    defer{elite_aac_book_destroy(book)}
    var data=blob();let n=data.count;if data.isEmpty{data.append(0)}
    let len=i32(),mode=u32(),argc=Int(u32());var args=[Int32]();for _ in 0..<argc{args.append(i32())}
    data.withUnsafeBufferPointer { p in
        var b=elite_aac_bits();precondition(elite_aac_bits_init(&b,p.baseAddress,n,len)==0)
        var out=[Int32](repeating:0,count:1024),used=0
        let code:Int32
        switch mode{
        case 0:var v:Int32=0;code=elite_aac_book_decode(book,&b,&v);out[0]=v;used=1
        case 1:let sections=Array(args.dropFirst(3));used=Int(args[0])*Int(args[1]);code=elite_aac_scales(&b,sections,UInt32(args[0]),UInt32(args[1]),args[2],book,&out,1024)
        case 2:code=elite_aac_tuple(&b,args[0],book,&out,1024);used=args[0]<=4 ? 4:2
        default:used=Int(args[1]);code=elite_aac_band(&b,args[0],book,&out,used)
        }
        eu(UInt32(code));eu(b.pos);if code==0{
            eq(UInt64(used),UInt64(u32()));vals(out,used)
            if used>0&&(mode==1||mode==2){
                var again=elite_aac_bits();precondition(elite_aac_bits_init(&again,p.baseAddress,n,len)==0);out[0] = -99
                let small:Int32
                if mode==1 {small=elite_aac_scales(&again,Array(args.dropFirst(3)),UInt32(args[0]),UInt32(args[1]),args[2],book,&out,used-1)}
                else{small=elite_aac_tuple(&again,args[0],book,&out,used-1)}
                precondition(small==3&&again.pos==0&&out[0] == -99);capacity+=1
            }
        }
    }
}
func geometry(){
    var data=blob();let n=data.count;if data.isEmpty{data.append(0)};let len=i32(),lb=u32(),sb=u32()
    data.withUnsafeBufferPointer{ p in
        var b=elite_aac_bits();precondition(elite_aac_bits_init(&b,p.baseAddress,n,len)==0);var g=elite_aac_geometry()
        let code=elite_aac_geometry_read(&b,lb,sb,&g);eu(UInt32(code));eu(b.pos)
        if code==0{
            eu(g.sequence);eu(g.shape);eu(g.max_sfb);eu(g.group_count);let groups=Int(g.group_count)
            let lengths=withUnsafeBytes(of:&g.group_lengths){a in Array(a.bindMemory(to:UInt32.self).prefix(groups))}
            for x in lengths{eu(x)}
            var out=[Int32](repeating:0,count:504);let c=elite_aac_sections_read(&b,&g,&out,504);eu(UInt32(c));eu(b.pos);if c==0{
                let used=groups*Int(g.max_sfb);vals(out,used)
                if used>0{
                    var again=elite_aac_bits(),gg=elite_aac_geometry()
                    precondition(elite_aac_bits_init(&again,p.baseAddress,n,len)==0&&elite_aac_geometry_read(&again,lb,sb,&gg)==0)
                    let before=again.pos;out[0] = -99
                    precondition(elite_aac_sections_read(&again,&gg,&out,used-1)==3&&again.pos==before&&out[0] == -99);capacity+=1
                }
            }
        }
    }
}
func bitReads(){
    var data=blob();let n=data.count;if data.isEmpty{data.append(0)};let len=i32(),count=Int(u32());var ops=[Int32]();for _ in 0..<count{ops.append(i32())}
    data.withUnsafeBufferPointer{ p in
        var b=elite_aac_bits();let code=elite_aac_bits_init(&b,p.baseAddress,n,len);eu(UInt32(code))
        if code==0{for op in ops{var value:Int32 = -99;let c=elite_aac_bits_read(&b,op,&value);eu(UInt32(c));eu(b.pos);if c==0{ei(value);values+=1}else{precondition(value == -99)}}}
    }
}
precondition(u32()==0x454c4d38)
while true{let op=u32();if op==UInt32.max{break};precondition(op<6);records+=1;counts[Int(op)]+=1;if op<=2{transport(op)}else if op==3{entropy()}else if op==4{geometry()}else{bitReads()}}
precondition(pos==bytes.count)
print("records=\(records) config=\(counts[0]) batch=\(counts[1]) raw=\(counts[2]) entropy=\(counts[3]) geometry=\(counts[4]) bits=\(counts[5]) values=\(values) units=\(units) capacity=\(capacity) output FNV1a64=\(String(format:"%016llx",digest))")
