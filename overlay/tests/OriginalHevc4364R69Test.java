package com.freeview.tv.proprietary;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Real P/B slice headers from the synthetic R55 stream, independently traced by FFmpeg. */
public final class OriginalHevc4364R69Test {
    static void check(boolean value, String why) {
        if (!value) throw new AssertionError(why);
    }
    static int n(String[] fields, int i) { return Integer.parseInt(fields[i]); }
    public static void main(String[] args) throws Exception {
        var units = new ArrayList<OriginalHevcPackets.Nal>();
        var stream = new OriginalHevcByteStream(1 << 20);
        byte[] raw = Files.readAllBytes(Path.of("tests/fixtures/hevc-r55-rps.hevc"));
        for (int i=0;i<raw.length;i+=19) stream.push(raw,i,Math.min(19,raw.length-i),units::add);
        stream.finish(units::add);
        byte[] sps = null, pps = null;
        for (var nal : units) {
            if (nal.type == 33) sps = nal.bytes;
            if (nal.type == 34) pps = nal.bytes;
            if (sps != null && pps != null) break;
        }
        var parameters = OriginalHevcInterHeader.parameters(sps, pps);
        check(parameters.width()==64 && parameters.height()==64 && parameters.pocBits()==8
                && parameters.temporal() && parameters.sao() && parameters.weightedP() && !parameters.weightedB(), "parameter syntax");
        List<String> reference = Files.readAllLines(Path.of("tests/fixtures/hevc-r69-headers-reference.txt"));
        int frames=0, rejected=0;
        for (var nal : units) {
            if (nal.type != 0 && nal.type != 1) continue;
            var h = OriginalHevcInterHeader.parse(parameters, nal.bytes);
            String[] f = reference.get(frames).split(" ");
            check(h.pocLsb()==n(f,0) && h.sliceType()==n(f,1), "POC/type");
            check(h.l0Count()==n(f,2) && h.l1Count()==n(f,3), "active lists");
            check(h.temporal()==(n(f,4)!=0) && h.collocatedL0()==(n(f,5)!=0) && h.collocatedIndex()==n(f,6), "temporal flags");
            check(h.maxMergeCandidates()==n(f,7) && h.qp()==n(f,8) && h.acrossSlices()==(n(f,9)!=0), "merge/QP/filter");
            check(h.headerBytes()==n(f,10) && h.payload().length>=2, "exact byte boundary");
            if (n(f,11)<0) check(h.weights()==null, "unexpected weighted header");
            else check(h.weights()!=null && h.weights().lumaDenom()==n(f,11)
                    && h.weights().chromaDenom()==n(f,11)+n(f,12)
                    && h.weights().l0().size()==h.l0Count(), "weight table");
            check(Arrays.equals(h.references().deltas(), Arrays.stream(f[13].split(",")).mapToInt(Integer::parseInt).toArray()), "RPS deltas");
            boolean[] used=h.references().used();
            check(used.length==f[14].length(),"RPS use count");
            for(int i=0;i<used.length;i++) check(used[i]==(f[14].charAt(i)=='1'),"RPS use flag");
            byte[] first=h.payload();first[0]^=1;
            check(first[0]!=h.payload()[0],"payload defensive copy");
            for(int i=0;i<=h.headerBytes()+3;i++){
                try {
                    OriginalHevcInterHeader.parse(parameters,Arrays.copyOf(nal.bytes,i));
                    throw new AssertionError("truncated arithmetic header accepted "+i);
                } catch(IOException expected) {rejected++;}
            }
            frames++;
        }
        check(frames==7 && reference.size()==frames, "seven real inter headers");
        System.out.println("PASS R69: "+frames+" real P/B headers (POC, reference sets, list counts, weighted flags, temporal and exact CABAC boundary); "+rejected+" truncations rejected");
    }
}
