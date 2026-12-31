package com.freeview.tv.proprietary;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Restricted single-layer HEVC P/B slice-header reader. Reads real NAL/RBSP
 * syntax and exposes the arithmetic payload boundary; does not decode CTUs.
 * Parameter sets with tiles, long-term references or PPS extensions fail closed; WPP rows are explicitly bounded.
 */
public final class OriginalHevcInterHeader {
    private OriginalHevcInterHeader() {}
    private static IOException bad(String why) { return new IOException("Unsupported or malformed HEVC inter header: " + why); }

    private static final class Bits implements OriginalHevcShortTermRps.Bits {
        final byte[] data;
        int pos;
        Bits(byte[] nal, int type) throws IOException {
            if (nal == null || nal.length < 3 || nal.length > 8 * 1024 * 1024
                    || (nal[0] & 0x81) != 0 || ((nal[0] & 126) >>> 1) != type
                    || (nal[1] & 248) != 0 || (nal[1] & 7) == 0 || (type>=32&&(nal[1]&7)!=1)) throw bad("NAL header");
            var out = new ByteArrayOutputStream();
            int zeros = 0;
            for (int i = 2; i < nal.length; i++) {
                int v = nal[i] & 255;
                if (zeros >= 2 && v == 3) {
                    if (i + 1 == nal.length || (nal[i + 1] & 255) > 3) throw bad("emulation prevention");
                    zeros = 0;
                    continue;
                }
                out.write(v);
                zeros = v == 0 ? zeros + 1 : 0;
            }
            data = out.toByteArray();
        }
        int read(int n) throws IOException {
            if (n < 0 || n > 30 || pos + (long)n > data.length * 8L) throw bad("truncated bits");
            int value = 0;
            for (int i = 0; i < n; i++, pos++) value = (value << 1) | ((data[pos >>> 3] >>> (7 - (pos & 7))) & 1);
            return value;
        }
        @Override public int bit() throws IOException { return read(1); }
        boolean flag() throws IOException { return bit() == 1; }
        int ue(int max) throws IOException {
            int leading = 0;
            while (!flag()) if (++leading > 20) throw bad("Exp-Golomb overflow");
            int value = (1 << leading) - 1 + read(leading);
            if (value > max) throw bad("Exp-Golomb bound");
            return value;
        }
        int se(int min, int max) throws IOException {
            int code = ue(Math.max(-min * 2, max * 2));
            int value = (code & 1) == 0 ? -(code / 2) : (code + 1) / 2;
            if (value < min || value > max) throw bad("signed syntax bound");
            return value;
        }
        void requireZero(String why) throws IOException { if (flag()) throw bad(why); }
        int align() throws IOException {
            if (!flag()) throw bad("alignment start");
            while ((pos & 7) != 0) requireZero("alignment padding");
            return pos >>> 3;
        }
    }

    public record Parameters(int spsId, int ppsId, int width, int height, int depth, int pocBits, int minCbSize, int ctuSize, int profileIdc, int parallelMergeLog2, int minTransformSize, int maxTransformSize, int interTransformDepth, int maxReorder,
            boolean scalingEnabled, boolean signHiding, boolean transformSkip, boolean qpDelta, int cbOffset, int crOffset,
            List<OriginalHevcShortTermRps> rps, boolean temporal, boolean sao, boolean outputFlag,
            int extraBits, boolean cabacInit, int defaultL0, int defaultL1, int baseQp,
            boolean chromaOffsets, boolean weightedP, boolean weightedB, boolean listModification,
            boolean acrossSlices, boolean overrideDeblock, boolean deblockDisabled, boolean transquantBypass, boolean headerExtension,
            int cropLeft,int cropTop,int displayWidth,int displayHeight,int intraTransformDepth,int betaOffset,int tcOffset,boolean strongSmoothing,boolean ampEnabled,int maxDpbPictures,int qpDeltaDepth,boolean wavefront,OriginalHevcScalingList scalingList,int maxTemporalId) {
        public Parameters { rps = List.copyOf(rps); }
    }

    public static Parameters parameters(byte[] sps, byte[] pps) throws IOException {
        Bits s = new Bits(sps, 33);
        s.read(4);
        int maxTemporalId=s.read(3);if(maxTemporalId>2)throw bad("unsupported temporal sublayer count");
        s.bit();
        int profileIdc=s.read(8)&31; // profile_space, tier_flag, profile_idc
        for (int i = 0; i < 3; i++) s.read(24); s.read(16); // remainder of general profile_tier_level
        if(maxTemporalId>0){boolean[] profile=new boolean[maxTemporalId],level=new boolean[maxTemporalId];for(int i=0;i<maxTemporalId;i++){profile[i]=s.flag();level[i]=s.flag();}for(int i=maxTemporalId;i<8;i++){if(s.read(2)!=0)throw bad("reserved temporal profile bits");}for(int i=0;i<maxTemporalId;i++){if(profile[i]){for(int j=0;j<3;j++)s.read(24);s.read(16);}if(level[i])s.read(8);}}
        int sid = s.ue(15);
        if (s.ue(3) != 1) throw bad("not 4:2:0");
        int width = s.ue(16384), height = s.ue(16384);
        if (width == 0 || height == 0) throw bad("empty frame");
        int cropLeft=0,cropTop=0,displayWidth=width,displayHeight=height;
        if(s.flag()){
            int left=s.ue(16384),right=s.ue(16384),top=s.ue(16384),bottom=s.ue(16384);
            // 4:2:0 conformance-window offsets are in chroma-sample units.
            long cw=2L*(left+right),ch=2L*(top+bottom);
            if(cw>=width||ch>=height)throw bad("invalid conformance window");
            cropLeft=2*left;cropTop=2*top;displayWidth=width-(int)cw;displayHeight=height-(int)ch;
        }
        int depth = 8 + s.ue(2);
        if (depth == 9 || 8 + s.ue(2) != depth) throw bad("unsupported bit depth");
        int pocBits = 4 + s.ue(12);
        boolean ordering=s.flag();int maxDpbBuffering=0,maxReorder=0;for(int layer=ordering?0:maxTemporalId;layer<=maxTemporalId;layer++){int dpb=s.ue(15),reorder=s.ue(dpb);s.ue(1048575);if(layer>0&&ordering&&(dpb<maxDpbBuffering||reorder<maxReorder))throw bad("temporal ordering bounds");maxDpbBuffering=dpb;maxReorder=reorder;}
        int minCbLog = 3 + s.ue(3), ctuLog = minCbLog + s.ue(3);
        if (ctuLog > 6) throw bad("coding tree size");
        int minTransformLog=2+s.ue(3),maxTransformLog=minTransformLog+s.ue(3);
        int interDepth=s.ue(6),intraDepth=s.ue(6);
        if(maxTransformLog>5)throw bad("transform size");
        boolean scalingEnabled=s.flag();OriginalHevcScalingList scalingList=scalingEnabled?(s.flag()?readScaling(s):OriginalHevcScalingList.defaults()):null;
        boolean ampEnabled=s.flag();
        boolean sao = s.flag();
        s.requireZero("PCM");
        int count = s.ue(64);
        List<OriginalHevcShortTermRps> sets = new ArrayList<>();
        for (int i = 0; i < count; i++) sets.add(OriginalHevcShortTermRps.read(s, sets, false));
        s.requireZero("long-term references");
        boolean temporal = s.flag();
        boolean strongSmoothing=s.flag(); // subsequent VUI is not needed for this header subset.

        Bits p = new Bits(pps, 34);
        int pid = p.ue(63);
        if (p.ue(15) != sid) throw bad("PPS/SPS link");
        p.requireZero("dependent slices");
        boolean output = p.flag();
        int extra = p.read(3);
        boolean signHiding=p.flag();
        boolean cabac = p.flag();
        int default0 = 1 + p.ue(15), default1 = 1 + p.ue(15);
        int base = 26 + p.se(-26, 25);
        p.bit(); boolean transformSkip=p.flag();
        boolean qpDelta=p.flag();int qpDeltaDepth=qpDelta?p.ue(6):0;
        int cbOffset=p.se(-12,12),crOffset=p.se(-12,12);
        boolean chroma = p.flag();
        boolean weightedP = p.flag(), weightedB = p.flag();
        boolean transquant = p.flag();
        p.requireZero("tiles");
        boolean wavefront=p.flag();
        boolean across = p.flag();
        boolean override = false, disabled = false;int betaOffset=0,tcOffset=0;
        if (p.flag()) {
            override = p.flag();
            disabled = p.flag();
            if (!disabled) { betaOffset=p.se(-6, 6); tcOffset=p.se(-6, 6); }
        }
        if(p.flag()){if(!scalingEnabled)throw bad("PPS scaling without SPS");scalingList=readScaling(p);}
        boolean modification = p.flag();
        int parallelMergeLog2=2+p.ue(ctuLog-2);
        boolean extension = p.flag();
        p.requireZero("PPS extension");
        return new Parameters(sid, pid, width, height, depth, pocBits, 1 << minCbLog, 1 << ctuLog, profileIdc, parallelMergeLog2, 1<<minTransformLog,1<<maxTransformLog,interDepth,maxReorder,scalingEnabled,signHiding,transformSkip,qpDelta,cbOffset,crOffset,sets, temporal, sao,
                output, extra, cabac, default0, default1, base, chroma, weightedP, weightedB,
                modification, across, override, disabled, transquant, extension,cropLeft,cropTop,displayWidth,displayHeight,intraDepth,betaOffset,tcOffset,strongSmoothing,ampEnabled,maxDpbBuffering+1,qpDeltaDepth,wavefront,scalingList,maxTemporalId);
    }

    private static OriginalHevcScalingList readScaling(Bits b)throws IOException{
        return OriginalHevcScalingList.read(new OriginalHevcScalingList.Reader(){
            public int bit()throws IOException{return b.bit();}
            public int ue(int max)throws IOException{return b.ue(max);}
            public int se(int min,int max)throws IOException{return b.se(min,max);}
        });
    }
    public record Weight(boolean lumaPresent, int lumaDelta, int lumaOffset, boolean chromaPresent,
            int cbDelta, int cbOffset, int crDelta, int crOffset) {}
    public record WeightTable(int lumaDenom, int chromaDenom, List<Weight> l0, List<Weight> l1) {
        public WeightTable { l0 = List.copyOf(l0); l1 = List.copyOf(l1); }
    }
    private static List<Weight> weights(Bits b, int count) throws IOException {
        boolean[] luma = new boolean[count], chroma = new boolean[count];
        for (int i = 0; i < count; i++) luma[i] = b.flag();
        for (int i = 0; i < count; i++) chroma[i] = b.flag();
        List<Weight> result = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            int w = 0, o = 0, cbw = 0, cbo = 0, crw = 0, cro = 0;
            if (luma[i]) { w = b.se(-128, 127); o = b.se(-128, 127); }
            if (chroma[i]) { cbw = b.se(-128,127); cbo = b.se(-512,511); crw = b.se(-128,127); cro = b.se(-512,511); }
            result.add(new Weight(luma[i], w, o, chroma[i], cbw, cbo, crw, cro));
        }
        return result;
    }
    private static WeightTable weightTable(Bits b, int l0, int l1) throws IOException {
        int luma = b.ue(7), chroma = luma + b.se(-7, 7);
        if (chroma < 0 || chroma > 7) throw bad("chroma denominator");
        return new WeightTable(luma, chroma, weights(b, l0), weights(b, l1));
    }
    private static int bitWidth(int count) { return 32 - Integer.numberOfLeadingZeros(count - 1); }
    private static List<Integer> modify(Bits b, int refs, int total) throws IOException {
        if (!b.flag()) return List.of();
        var indices = new ArrayList<Integer>();
        for (int i = 0; i < refs; i++) {
            int index = b.read(bitWidth(total));
            if (index >= total) throw bad("reference-list modification");
            indices.add(index);
        }
        return List.copyOf(indices);
    }

    // Android API 30 and older Fire TV builds do not implement Java 16
    // Stream.toList(). Use plain collections and defensive byte copies.
    private static List<byte[]> copyRows(List<byte[]> input){
        if(input.isEmpty())return List.of();
        var out=new ArrayList<byte[]>(input.size());
        for(byte[] row:input)out.add(row.clone());
        return java.util.Collections.unmodifiableList(out);
    }
    public record Header(int nalType, int sliceType, int pocLsb, OriginalHevcShortTermRps references,
            boolean output, boolean temporal, boolean saoLuma, boolean saoChroma,
            int l0Count, int l1Count, List<Integer> l0Modification, List<Integer> l1Modification,
            boolean mvdL1Zero, boolean cabacInit, boolean collocatedL0, int collocatedIndex,
            WeightTable weights, int maxMergeCandidates, int qp, boolean acrossSlices,
            int headerBytes, byte[] payload,boolean deblockDisabled,int betaOffset,int tcOffset,List<byte[]> rows) {
        public Header { l0Modification = List.copyOf(l0Modification); l1Modification = List.copyOf(l1Modification);payload = payload.clone();rows=copyRows(rows); }
        @Override public byte[] payload() { return payload.clone(); }
        @Override public List<byte[]> rows(){return rows.isEmpty()?List.of(payload.clone()):copyRows(rows);}
    }

    /** Parse TRAIL_N/TRAIL_R, first independent P/B slice, with short-term references. */
    public static Header parse(Parameters p, byte[] nal) throws IOException {
        if (p == null || nal == null || nal.length < 3) throw bad("missing parameters or slice");
        int type = (nal[0] & 126) >>> 1;
        int tid=(nal[1]&7)-1;if(type>3||tid<0||tid>p.maxTemporalId()||type<=1&&tid!=0||type==2&&tid!=p.maxTemporalId()||type==3&&(tid!=1||p.maxTemporalId()!=2))throw bad("unsupported temporal inter NAL");
        Bits b = new Bits(nal, type);
        if (!b.flag() || b.ue(63) != p.ppsId()) throw bad("not first slice or PPS mismatch");
        for (int i = 0; i < p.extraBits(); i++) b.bit();
        int sliceType = b.ue(2);
        if(sliceType==2||type>=2&&sliceType!=0)throw bad("unsupported temporal slice type");
        boolean isB = sliceType == 0, output = !p.outputFlag() || b.flag();
        int poc = b.read(p.pocBits());
        OriginalHevcShortTermRps references;
        if (!b.flag()) references = OriginalHevcShortTermRps.read(b, p.rps(), true);
        else {
            if (p.rps().isEmpty()) throw bad("empty SPS reference sets");
            int index = p.rps().size() == 1 ? 0 : b.read(bitWidth(p.rps().size()));
            if (index >= p.rps().size()) throw bad("SPS reference-set index");
            references = p.rps().get(index);
        }
        int total = 0;
        for (boolean used : references.used()) if (used) total++;
        if (total == 0) throw bad("missing active references");
        boolean temporal = p.temporal() && b.flag();
        boolean saoLuma = p.sao() && b.flag(), saoChroma = p.sao() && b.flag();
        int l0 = p.defaultL0(), l1 = isB ? p.defaultL1() : 0;
        if (b.flag()) { l0 = 1 + b.ue(15); if (isB) l1 = 1 + b.ue(15); }
        List<Integer> mod0 = List.of(), mod1 = List.of();
        if (p.listModification() && total > 1) {
            mod0 = modify(b, l0, total);
            if (isB) mod1 = modify(b, l1, total);
        }
        boolean zero = isB && b.flag(), cabac = p.cabacInit() && b.flag(), collocated0 = true;
        int collocated = 0;
        if (temporal) {
            if (isB) collocated0 = b.flag();
            int active = collocated0 ? l0 : l1;
            if (active > 1) collocated = b.ue(active - 1);
        }
        WeightTable weights = ((isB && p.weightedB()) || (!isB && p.weightedP())) ? weightTable(b, l0, l1) : null;
        int merge = 5 - b.ue(4);
        int qp = p.baseQp() + b.se(-87, 77);
        if (qp < -6 * (p.depth() - 8) || qp > 51) throw bad("slice QP");
        if (p.chromaOffsets()) { b.se(-12,12); b.se(-12,12); }
        boolean disabled = p.deblockDisabled();int betaOffset=p.betaOffset(),tcOffset=p.tcOffset();
        if (p.overrideDeblock() && b.flag()) {
            disabled = b.flag();
            if (!disabled) { betaOffset=b.se(-6,6);tcOffset=b.se(-6,6); }
        }
        boolean across = p.acrossSlices() && (!disabled || saoLuma || saoChroma) && b.flag();
        List<Integer> entries=new ArrayList<>();
        if(p.wavefront()){int count=b.ue(4095);if(count>0){int size=1+b.ue(29);for(int i=0;i<count;i++)entries.add(b.read(size)+1);}}
        if (p.headerExtension()) { int n = b.ue(65536); for (int i=0;i<n;i++) b.read(8); }
        int bytes = b.align();
        byte[] payload = Arrays.copyOfRange(b.data, bytes, b.data.length);
        if (payload.length < 2) throw bad("arithmetic payload absent");
        List<byte[]> rows=p.wavefront()?OriginalHevcWavefrontRows.split(nal,b.data,bytes,entries,(p.height()+p.ctuSize()-1)/p.ctuSize()):List.of();
        return new Header(type, sliceType, poc, references, output, temporal, saoLuma, saoChroma,
                l0, l1, mod0, mod1, zero, cabac, collocated0, collocated, weights, merge, qp, across, bytes, payload,disabled,betaOffset,tcOffset,rows);
    }
}
