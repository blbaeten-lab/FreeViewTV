package com.freeview.tv.proprietary;

import java.util.Arrays;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/** Independent native-FLAC integer decoder. Bounded in-memory file API; no external codecs. */
public final class OriginalFlac {
    private OriginalFlac() {}
    public static final class Audio {
        public final int rate, channels, bits;
        public final int[] samples;
        Audio(int r,int c,int b,int[] s){rate=r;channels=c;bits=b;samples=s;}
        public short[] pcm16(){short[] o=new short[samples.length]; for(int i=0;i<o.length;i++)o[i]=(short)(bits>16?samples[i]>>(bits-16):samples[i]<<(16-bits));return o;}
    }
    private static IllegalArgumentException bad(){return new IllegalArgumentException("Invalid or unsupported FLAC");}
    private static void require(boolean b){if(!b)throw bad();}
    private static final class Bits {
        final byte[] a; int p;
        Bits(byte[] a){this.a=a;}
        long u(int n){require(n>=0&&n<=33&&p+n<=a.length*8);long v=0;while(n-->0){v=(v<<1)|((a[p>>>3]>>>(7-(p&7)))&1);p++;}return v;}
        long s(int n){if(n==0)return 0;long v=u(n);return (v<<(64-n))>>(64-n);}
        int unary(){int n=0;while(u(1)==0){require(++n<=16777216);}return n;}
        int pos(){require((p&7)==0);return p>>>3;}
        void skipBytes(int n){require(n>=0 && n<=a.length-pos());p+=8*n;}
        void align(){while((p&7)!=0)require(u(1)==0);}
    }
    private static int crc(byte[] a,int start,int end,int width,int poly){int v=0,mask=(1<<width)-1;for(int i=start;i<end;i++){v^=(a[i]&255)<<(width-8);for(int j=0;j<8;j++)v=((v<<1)^((v&(1<<(width-1)))!=0?poly:0))&mask;}return v;}
    private static long number(Bits b){int first=(int)b.u(8);if(first<128)return first;int n=0;for(int m=128;(first&m)!=0&&m!=0;m>>=1)n++;require(n>=2&&n<=7);long value=first&((1<<(7-n))-1);for(int i=1;i<n;i++){long next=b.u(8);require((next&192)==128);value=(value<<6)|(next&63);}long minimum=n==2?128:1L<<(5*n-4);require(value>=minimum&&value<(1L<<36));return value;}
    /** STREAMINFO MD5 covers signed interleaved little-endian PCM, rounded to whole bytes. */
    private static void verifyDigest(byte[] expected,int[] samples,int length,int bits){boolean present=false;for(byte b:expected)present|=b!=0;if(!present)return;try{MessageDigest digest=MessageDigest.getInstance("MD5");int bytes=(bits+7)/8;byte[] chunk=new byte[8192];int at=0;for(int i=0;i<length;i++){int v=samples[i];for(int j=0;j<bytes;j++){chunk[at++]=(byte)(v>>(8*j));if(at==chunk.length){digest.update(chunk);at=0;}}}digest.update(chunk,0,at);require(MessageDigest.isEqual(expected,digest.digest()));}catch(NoSuchAlgorithmException e){throw new IllegalStateException("MD5 unavailable",e);}}
    private static long checked(long v,int bits){require(v>=-(1L<<(bits-1))&&v<(1L<<(bits-1)));return v;}
    private static void residual(Bits b,long[] x,int order){int method=(int)b.u(2);require(method<=1);int kbits=4+method;int parts=1<<(int)b.u(4);require(x.length%parts==0&&x.length/parts>=order);int at=order;for(int part=0;part<parts;part++){int count=x.length/parts-(part==0?order:0);int k=(int)b.u(kbits);if(k==(1<<kbits)-1){int raw=(int)b.u(5);for(int i=0;i<count;i++)x[at++]=b.s(raw);}else for(int i=0;i<count;i++){long v=((long)b.unary()<<k)|b.u(k);x[at++]=(v>>>1)^-(v&1);}}require(at==x.length);}
    private static long[] sub(Bits b,int n,int bits){require(b.u(1)==0);int type=(int)b.u(6);int waste=b.u(1)==1?b.unary()+1:0;require(waste<bits);int depth=bits-waste;long[] x=new long[n];if(type==0){Arrays.fill(x,b.s(depth));}else if(type==1){for(int i=0;i<n;i++)x[i]=b.s(depth);}else {boolean fixed=type>=8&&type<=12;require(fixed||type>=32);int order=fixed?type-8:type-31;require(order<=n);for(int i=0;i<order;i++)x[i]=b.s(depth);int shift=0;long[] coeff=null;if(!fixed){int precision=(int)b.u(4)+1;require(precision!=16);shift=(int)b.s(5);coeff=new long[order];for(int j=0;j<order;j++)coeff[j]=b.s(precision);}residual(b,x,order);for(int i=order;i<n;i++){long pred=0;if(fixed){switch(order){case 1:pred=x[i-1];break;case 2:pred=2*x[i-1]-x[i-2];break;case 3:pred=3*x[i-1]-3*x[i-2]+x[i-3];break;case 4:pred=4*x[i-1]-6*x[i-2]+4*x[i-3]-x[i-4];break;default:break;}}else{for(int j=0;j<order;j++)pred+=coeff[j]*x[i-j-1];if(shift>=0)pred>>=shift;else {require(pred<=(Long.MAX_VALUE>>-shift)&&pred>=(Long.MIN_VALUE>>-shift));pred<<=-shift;}}try{x[i]=checked(Math.addExact(x[i],pred),depth);}catch(ArithmeticException e){throw bad();}}}for(int i=0;i<n;i++)x[i]=checked(x[i]<<waste,bits);return x;}
    /** Decode one complete FLAC frame with the native Matroska STREAMINFO metadata. */
    public static Audio decodeFrame(byte[] privateData, byte[] frame) {
        if(OriginalHevcNativeMath.flacActive())return OriginalHevcNativeMath.flac(privateData,frame);
        require(privateData!=null && frame!=null && frame.length>=8 && frame.length<=4*1024*1024);
        int offset;
        if(privateData.length==34) offset=0;
        else {require(privateData.length>=42 && privateData[0]=='f' && privateData[1]=='L' && privateData[2]=='a' && privateData[3]=='C' && (privateData[4]&127)==0 && privateData[5]==0 && privateData[6]==0 && privateData[7]==34);offset=8;}
        Bits b=new Bits(frame);require(b.u(14)==0x3ffe && b.u(1)==0);b.u(1);int bs=(int)b.u(4);require(bs!=0);b.u(12);number(b);
        int n=bs==1?192:bs<=5?576<<(bs-2):bs==6?(int)b.u(8)+1:bs==7?(int)b.u(16)+1:256<<(bs-8);
        byte[] file=new byte[42+frame.length];file[0]='f';file[1]='L';file[2]='a';file[3]='C';file[4]=(byte)128;file[7]=34;
        System.arraycopy(privateData,offset,file,8,34);
        file[21]&=(byte)240;file[22]=(byte)(n>>>24);file[23]=(byte)(n>>>16);file[24]=(byte)(n>>>8);file[25]=(byte)n;
        Arrays.fill(file,26,42,(byte)0);System.arraycopy(frame,0,file,42,frame.length);
        return decode(file);
    }
    public static Audio decode(byte[] data){require(data!=null&&data.length>=42&&data.length<=32*1024*1024);Bits b=new Bits(data);require(b.u(32)==0x664c6143L);boolean last=false;int rate=0,channels=0,bits=0,maxBlock=0;long total=0;byte[] expectedDigest=new byte[16];int meta=0;while(!last){last=b.u(1)!=0;int type=(int)b.u(7),len=(int)b.u(24);require(type!=127);if(meta++==0){require(type==0&&len==34);b.u(16);maxBlock=(int)b.u(16);b.u(24);b.u(24);rate=(int)b.u(20);channels=(int)b.u(3)+1;bits=(int)b.u(5)+1;total=(b.u(4)<<32)|b.u(32);for(int i=0;i<16;i++)expectedDigest[i]=(byte)b.u(8);}else {require(type!=0);b.skipBytes(len);}}require(rate>0&&bits>=4&&bits<=32&&maxBlock>0&&total*channels<=8_000_000);boolean unknown=total==0;int[] out=new int[unknown?Math.min(8_000_000,maxBlock*channels):(int)total*channels];int at=0;while(b.pos()<data.length){int start=b.pos();require(b.u(14)==0x3ffe&&b.u(1)==0);b.u(1);int bs=(int)b.u(4),sr=(int)b.u(4),ca=(int)b.u(4),sz=(int)b.u(3);require(b.u(1)==0&&bs!=0&&sr!=15&&ca<=10&&sz!=3);number(b);int n=bs==1?192:bs<=5?576<<(bs-2):bs==6?(int)b.u(8)+1:bs==7?(int)b.u(16)+1:256<<(bs-8);int[] rates={rate,88200,176400,192000,8000,16000,22050,24000,32000,44100,48000,96000};int frameRate=sr<12?rates[sr]:sr==12?(int)b.u(8)*1000:sr==13?(int)b.u(16):(int)b.u(16)*10;int[] depths={bits,8,12,0,16,20,24,32};require(depths[sz]==bits&&frameRate==rate&&n<=maxBlock&&at+(long)n*channels<=8_000_000&&(ca<=7?ca+1:2)==channels);int required=at+n*channels;if(required>out.length){require(unknown);out=Arrays.copyOf(out,Math.min(8_000_000,Math.max(required,out.length*2)));}int headerEnd=b.pos();require(b.u(8)==crc(data,start,headerEnd,8,7));long[][] x=new long[channels][];for(int c=0;c<channels;c++)x[c]=sub(b,n,bits+((ca==8&&c==1||ca==9&&c==0||ca==10&&c==1)?1:0));b.align();int end=b.pos();require(b.u(16)==crc(data,start,end,16,0x8005));for(int i=0;i<n;i++){if(ca==8)x[1][i]=x[0][i]-x[1][i];else if(ca==9)x[0][i]+=x[1][i];else if(ca==10){long side=x[1][i],mid=(x[0][i]<<1)|(side&1);x[0][i]=(mid+side)>>1;x[1][i]=(mid-side)>>1;}for(int c=0;c<channels;c++)out[at++]=(int)checked(x[c][i],bits);}}require(at>0&&(unknown||at==out.length));verifyDigest(expectedDigest,out,at,bits);return new Audio(rate,channels,bits,unknown?Arrays.copyOf(out,at):out);}
}
