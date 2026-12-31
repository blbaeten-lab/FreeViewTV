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
print("PASS unified Swift link: five modules, 8/10 bit, \(samples) reconstructed output samples")
