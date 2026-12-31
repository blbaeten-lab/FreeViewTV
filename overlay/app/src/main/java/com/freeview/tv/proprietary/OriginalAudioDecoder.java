package com.freeview.tv.proprietary;

/** Stateless original software decoders. Output is signed interleaved PCM16. */
public final class OriginalAudioDecoder {
    private OriginalAudioDecoder() {}
    private static final int LIMIT = 4 * 1024 * 1024;
    private static final int[] STEP = {7,8,9,10,11,12,13,14,16,17,19,21,23,25,28,31,34,37,41,45,50,55,60,66,73,80,88,97,107,118,130,143,157,173,190,209,230,253,279,307,337,371,408,449,494,544,598,658,724,796,876,963,1060,1166,1282,1411,1552,1707,1878,2066,2272,2499,2749,3024,3327,3660,4026,4428,4871,5358,5894,6484,7132,7845,8630,9493,10442,11487,12635,13899,15289,16818,18500,20350,22385,24623,27086,29794,32767};
    private static final int[] INDEX = {-1,-1,-1,-1,2,4,6,8};
    private static void check(byte[] data) { if (data == null || data.length > LIMIT) throw new IllegalArgumentException("invalid packet size"); }
    public static short[] pcm(byte[] data, int bits, boolean bigEndian) {
        check(data); if(bits != 8 && bits != 16 && bits != 24 && bits != 32) throw new IllegalArgumentException("unsupported PCM depth");
        int n=bits/8; if(data.length%n!=0) throw new IllegalArgumentException("partial sample");
        if(OriginalHevcNativeMath.audioActive())return OriginalHevcNativeMath.audio(data,0,bits,bigEndian?1:0,null);
        short[] out=new short[data.length/n];
        for(int i=0;i<out.length;i++) { int v=0; for(int j=0;j<n;j++) v=(v<<8)|(data[i*n+(bigEndian?j:n-1-j)]&255); out[i]=(short)(bits==8?(v-128)<<8: v >>> (bits-16)); }
        return out;
    }
    public static short[] g711(byte[] data, boolean alaw) {
        check(data); if(OriginalHevcNativeMath.audioActive())return OriginalHevcNativeMath.audio(data,1,alaw?1:0,0,null);
        short[] out=new short[data.length];
        for(int i=0;i<data.length;i++) { int u=data[i]&255, t;
            if(alaw){u^=0x55; int s=(u>>4)&7; t=(u&15)<<4; t+=s==0?8:264; if(s>1)t<<=s-1; out[i]=(short)((u&128)!=0?t:-t);}
            else {u^=255; t=(((u&15)<<3)+132)<<((u>>4)&7); out[i]=(short)((u&128)!=0?132-t:t-132);}
        } return out;
    }
    /** WAV IMA ADPCM, mono or stereo, one complete block. */
    public static short[] imaWav(byte[] block,int channels) {return imaWav(block,channels,false);}
    // Matroska ACM interoperability uses one multiply before the final
    // three-bit shift. Keep the legacy WAV reference shift-add API intact.
    static short[] imaAcm(byte[] block,int channels){return imaWav(block,channels,true);}
    private static short[] imaWav(byte[] block,int channels,boolean multiply) {
        check(block); if(channels<1||channels>2||block.length<4*channels||(block.length-4*channels)%(4*channels)!=0) throw new IllegalArgumentException("invalid IMA block");
        if(OriginalHevcNativeMath.audioActive())return OriginalHevcNativeMath.audio(block,2,channels,multiply?1:0,null);
        int frames=1+(block.length-4*channels)*2/channels; short[] out=new short[frames*channels]; int[] p=new int[channels], idx=new int[channels];
        for(int c=0;c<channels;c++){int off=c*4;p[c]=(short)((block[off]&255)|((block[off+1]&255)<<8));idx[c]=block[off+2]&255;if(idx[c]>88||block[off+3]!=0)throw new IllegalArgumentException("invalid IMA header");out[c]=(short)p[c];}
        int frame=1; for(int off=4*channels;off<block.length;off+=4*channels,frame+=8) for(int c=0;c<channels;c++) for(int j=0;j<8;j++){
            int code=(block[off+c*4+j/2]>>((j%2)*4))&15,step=STEP[idx[c]];
            int diff;if(multiply)diff=((2*(code&7)+1)*step)>>3;else{diff=step>>3;if((code&1)!=0)diff+=step>>2;if((code&2)!=0)diff+=step>>1;if((code&4)!=0)diff+=step;}
            p[c]=Math.max(-32768,Math.min(32767,p[c]+((code&8)!=0?-diff:diff)));idx[c]=Math.max(0,Math.min(88,idx[c]+INDEX[code&7]));out[(frame+j)*channels+c]=(short)p[c];
        }return out;
    }
    /** Microsoft ADPCM, one complete WAV block with the file's coefficient table. */
    public static short[] msAdpcm(byte[] block,int channels,int[][] coefficients) {
        check(block); if(channels<1||channels>2||block.length<7*channels||coefficients==null||coefficients.length<1||coefficients.length>256)throw new IllegalArgumentException("invalid MS ADPCM block");
        if(OriginalHevcNativeMath.audioActive()){
            // Java rejects only selected predictor rows; preserve that contract.
            int[] flat=new int[coefficients.length*2];
            for(int c=0;c<channels;c++){int ix=block[c]&255;if(ix>=coefficients.length||coefficients[ix]==null||coefficients[ix].length!=2)throw new IllegalArgumentException("predictor");flat[2*ix]=coefficients[ix][0];flat[2*ix+1]=coefficients[ix][1];}
            return OriginalHevcNativeMath.audio(block,3,channels,0,flat);
        }
        final int[] adaptation={230,230,230,230,307,409,512,614,768,614,512,409,307,230,230,230};
        int frames=2+(block.length-7*channels)*2/channels; short[] out=new short[frames*channels];
        int[] delta=new int[channels],s1=new int[channels],s2=new int[channels],a=new int[channels],b=new int[channels];
        java.nio.ByteBuffer buf=java.nio.ByteBuffer.wrap(block).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        for(int c=0;c<channels;c++){int ix=buf.get()&255;if(ix>=coefficients.length||coefficients[ix]==null||coefficients[ix].length!=2)throw new IllegalArgumentException("predictor");a[c]=coefficients[ix][0];b[c]=coefficients[ix][1];if(a[c]<Short.MIN_VALUE||a[c]>Short.MAX_VALUE||b[c]<Short.MIN_VALUE||b[c]>Short.MAX_VALUE)throw new IllegalArgumentException("coefficient");}
        for(int c=0;c<channels;c++){delta[c]=buf.getShort();if(delta[c]<16)throw new IllegalArgumentException("delta");}
        for(int c=0;c<channels;c++)s1[c]=buf.getShort();
        for(int c=0;c<channels;c++){s2[c]=buf.getShort();out[c]=(short)s2[c];out[channels+c]=(short)s1[c];}
        int pos=2*channels;
        while(buf.hasRemaining()){int v=buf.get()&255;for(int shift=4;shift>=0;shift-=4){int c=pos%channels,code=(v>>shift)&15;long predict=((long)s1[c]*a[c]+(long)s2[c]*b[c])/256+(long)(code<8?code:code-16)*delta[c];int sample=(int)Math.max(-32768,Math.min(32767,predict));s2[c]=s1[c];s1[c]=sample;out[pos++]=(short)sample;delta[c]=(int)Math.min(Integer.MAX_VALUE,Math.max(16,(long)delta[c]*adaptation[code]/256));}}
        return out;
    }
}
