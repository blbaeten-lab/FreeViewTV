import EliteOriginalAac
import EliteOriginalAudio
import Foundation
import EliteOriginalMatroska
import EliteOriginalTs
import EliteOriginalFlac
import EliteOriginalMath
import EliteOriginalMotion
import EliteOriginalLoopfilter
import EliteOriginalIntra
import EliteOriginalCabac
var samples=0
for depth:UInt32 in [8,10] {
    let mid=UInt16(1 << (depth-1))
    let bits:[UInt8]=[0,0,0]
    var decoder=elite_cabac(), context=elite_cabac_context(), mode:Int32 = -1
    bits.withUnsafeBufferPointer { p in
        precondition(elite_cabac_reset(&decoder,p.baseAddress,p.count)==0)
        precondition(elite_cabac_init_context(&context,0,0)==0)
        precondition(elite_cabac_decision(&decoder,&context,&mode)==0 && mode==0)
    }
    let refs=[UInt16](repeating:mid,count:9), coeff=[Int32](repeating:0,count:16)
    var intra=[UInt16](repeating:0,count:16), residual=[Int32](repeating:0,count:16)
    var stats=elite_intra_stats()
    precondition(elite_hevc_intra_predict_filtered(refs,9,refs,9,4,depth,UInt32(mode),1,1,&intra,16,&stats)==0)
    precondition(elite_hevc_inverse_transform(coeff,16,&residual,16,4,depth,0)==0)
    let reconstructed=zip(intra,residual).map { pair -> UInt16 in
        precondition(pair.0==mid && pair.1==0);return UInt16(Int32(pair.0)+pair.1)
    }
    var predicted=[UInt16](repeating:0,count:16), filtered=[UInt16](repeating:0,count:16)
    reconstructed.withUnsafeBufferPointer { p in
        var plane=elite_motion_plane(samples:p.baseAddress,sample_count:p.count,width:4,height:4,depth:depth)
        precondition(elite_hevc_motion_predict(&plane,0,0,0,0,4,4,0,&predicted,16)==0)
    }
    var sao=elite_sao_params(type:0,position:0,offset0:0,offset1:0,offset2:0,offset3:0)
    var changed:UInt32=99
    precondition(elite_hevc_sao_plane(predicted,16,&filtered,16,4,4,depth,&sao,nil,0,&changed)==0 && changed==0)
    precondition(filtered.allSatisfy{$0==mid});samples += filtered.count
}
print("PASS unified Swift link: five video math modules, 8/10 bit, \(samples) reconstructed output samples")

precondition(CommandLine.arguments.count==2)
let vector=[UInt8](try Data(contentsOf:URL(fileURLWithPath:CommandLine.arguments[1])))
var cursor=0
func read32()->UInt32{
    precondition(cursor+4<=vector.count)
    let x=(UInt32(vector[cursor])<<24)|(UInt32(vector[cursor+1])<<16)|(UInt32(vector[cursor+2])<<8)|UInt32(vector[cursor+3]);cursor+=4;return x
}
func take(_ n:Int)->[UInt8]{precondition(cursor+n<=vector.count);let a=Array(vector[cursor..<cursor+n]);cursor+=n;return a}
func el(_ id:UInt32,_ data:[UInt8])->[UInt8]{
    let width=id>0xffffff ? 4 : id>0xffff ? 3 : id>255 ? 2 : 1
    var h=[UInt8]();for j in 0..<width{h.append(UInt8(truncatingIfNeeded:id>>(8*(width-j-1))))}
    if data.count<127 {h.append(UInt8(128|data.count))}
    else{h.append(UInt8(64|(data.count>>8)));h.append(UInt8(truncatingIfNeeded:data.count))}
    return h+data
}
func tsPacket(_ pid:Int,_ payload:[UInt8])->[UInt8]{
    precondition(payload.count<=183)
    var packet=[UInt8](repeating:255,count:188)
    packet[0]=0x47;packet[1]=UInt8(64|(pid>>8));packet[2]=UInt8(truncatingIfNeeded:pid);packet[3]=0x30
    let len=183-payload.count;packet[4]=UInt8(len);if len>0{packet[5]=0}
    packet.replaceSubrange((5+len)..<188,with:payload);return packet
}
precondition(read32()==0x454c4d37)
var audioCount=0,negatives=0
for _ in 0..<2{
    let priv=take(Int(read32())),frame=take(Int(read32()))
    precondition(read32()==0)
    let rate=read32(),channels=read32(),depth=read32(),count=Int(read32())
    let expected=(0..<count).map{_ in Int32(bitPattern:read32())}
    let track=el(0xd7,[1])+el(0x83,[2])+el(0x86,Array("A_FLAC".utf8))+el(0x63a2,priv)
    let cluster=el(0xe7,[0])+el(0xa3,[0x81,0,0,0x80]+frame)
    let segment=el(0x1654ae6b,el(0xae,track))+el(0x1f43b675,cluster)
    let mkv=el(0x1a45dfa3,el(0x4282,Array("matroska".utf8)))+el(0x18538067,segment)
    var mt=elite_mkv_track(),mp=elite_mkv_packet(),mtc=0,mpc=0
    precondition(elite_mkv_index(mkv,mkv.count,&mt,1,&mp,1,&mtc,&mpc)==0&&mtc==1&&mpc==1&&mp.pts_ns==0&&Int(mp.size)==frame.count)
    precondition(elite_mkv_seek(&mp,1,0,0)==0)
    let mo=Int(mp.offset),po=Int(mt.private_offset)
    let frameFromMkv=Array(mkv[mo..<mo+Int(mp.size)]),privateFromMkv=Array(mkv[po..<po+Int(mt.private_size)])
    precondition(frameFromMkv==frame&&privateFromMkv==priv)
    var info=elite_flac_info(),pcm=[Int32](repeating:0,count:count),actual=0
    precondition(elite_flac_decode_frame(privateFromMkv,privateFromMkv.count,frameFromMkv,frameFromMkv.count,&pcm,count,&info,&actual)==0)
    precondition(actual==count&&info.sample_rate==rate&&info.channels==channels&&info.bits==depth&&pcm==expected)
    negatives+=pcm.filter{$0<0}.count
    let pat:[UInt8]=[0,0,0xb0,13,0,1,0xc1,0,0,0,1,0xe0,100,0,0,0,0]
    let pmt:[UInt8]=[0,2,0xb0,18,0,1,0xc1,0,0,0xe1,0,0xf0,0,6,0xe1,0,0xf0,0,0,0,0,0]
    let len=frame.count+8
    let pes:[UInt8]=[0,0,1,0xbd,UInt8(len>>8),UInt8(truncatingIfNeeded:len),0x80,0x80,5,0x21,0,5,0xbf,0x21]+frame
    let ts=tsPacket(0,pat)+tsPacket(100,pmt)+tsPacket(256,pes)
    var st=elite_ts_stream(),sp=elite_ts_pes(),sc=0,pc=0,used=0,arena=[UInt8](repeating:0,count:128)
    precondition(elite_ts_demux(ts,ts.count,&st,1,&sp,1,&arena,128,&sc,&pc,&used)==0&&sc==1&&pc==1&&used==frame.count&&sp.pts90k==90000&&sp.stream_type==6)
    let start=Int(sp.payload_offset),fromTs=Array(arena[start..<start+Int(sp.size)])
    precondition(fromTs==frame)
    precondition(elite_flac_decode_frame(privateFromMkv,privateFromMkv.count,fromTs,fromTs.count,&pcm,count,&info,&actual)==0&&actual==count&&pcm==expected)
    audioCount+=count
}
precondition(negatives>0)
print("PASS unified Swift demux/FLAC: two procedural frames, \(audioCount) exact signed PCM samples through each Matroska and TS PES route")

let asc:[UInt8]=[0x11,0x90],adts:[UInt8]=[0xff,0xf1,0x4c,0x80,1,0x1f,0xfc,0x60]
var ac=elite_aac_config(),unit=elite_aac_unit(),count=0
precondition(elite_aac_config_parse(asc,2,&ac)==0&&ac.sample_rate==48000&&ac.channels==2)
precondition(elite_aac_adts(adts,adts.count,0,&unit,1,&count)==0&&count==1&&unit.payload_size==1&&unit.payload_offset==7)
let codes:[Int32]=[0,2,3],lengths:[Int32]=[1,2,2],symbols:[Int32]=[-7,19,42]
var book:OpaquePointer?=nil
precondition(elite_aac_book_create(codes,lengths,symbols,3,&book)==0&&book != nil)
let payload=Array(adts[Int(unit.payload_offset)..<Int(unit.payload_offset)+Int(unit.payload_size)])
payload.withUnsafeBufferPointer { p in
    var b=elite_aac_bits(),x:Int32=0,y:Int32=0
    precondition(elite_aac_bits_init(&b,p.baseAddress,p.count,3)==0)
    precondition(elite_aac_book_decode(book,&b,&x)==0&&elite_aac_book_decode(book,&b,&y)==0&&x == -7&&y==42&&b.pos==3)
}
elite_aac_book_destroy(book)
let pcm:[UInt8]=[0,128,255],law:[UInt8]=[255,0,128],ima:[UInt8]=[0,0,0,0,0x11,0x11,0x11,0x11]
var out=[Int16](repeating:0,count:9)
precondition(elite_audio_pcm(pcm,3,8,0,&out,9,&count)==0&&count==3&&out[0] == -32768&&out[1]==0&&out[2]==32512)
precondition(elite_audio_g711(law,3,0,&out,9,&count)==0&&count==3&&out[0]==0&&out[1] == -32124&&out[2]==32124)
precondition(elite_audio_ima(ima,8,1,0,&out,9,&count)==0&&count==9&&out[1]==1)
precondition(elite_audio_ima(ima,8,1,1,&out,9,&count)==0&&count==9&&out[1]==2)
print("PASS unified AAC synthetic-prefix symbols -7,42; PCM/G711 and distinct WAV/ACM IMA outputs")
