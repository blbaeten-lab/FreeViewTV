package com.freeview.tv.nativecore;
import java.io.IOException;
import java.nio.*;
import java.nio.charset.StandardCharsets;
/** Initial container framing primitives, not a complete demultiplexer. */
public final class ContainerHeaders {
    public static final class Box {public final String type;public final long size;public final int header;Box(String t,long s,int h){type=t;size=s;header=h;}}
    public static Box mp4(byte[] data,int offset)throws IOException{if(offset<0||offset>data.length-8)throw new IOException("Truncated box");ByteBuffer b=ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN);long size=(b.getInt(offset) & 0xffffffffL);String type=new String(data,offset+4,4,StandardCharsets.US_ASCII);int header=8;if(size==1){if(offset>data.length-16)throw new IOException("Truncated extended box");size=b.getLong(offset+8);header=16;if(size<16)throw new IOException("Invalid extended size");}if(size!=0&&size<header)throw new IOException("Invalid box size");return new Box(type,size,header);}
    public static final class Vint {public final long value;public final int width;public final boolean unknown;Vint(long v,int w,boolean u){value=v;width=w;unknown=u;}}
    public static Vint ebml(byte[] data,int offset,boolean id)throws IOException{if(offset<0||offset>=data.length)throw new IOException("Truncated EBML");int first=data[offset]&255,mask=128,width=1;while(mask!=0&&(first&mask)==0){mask>>=1;width++;}if(mask==0||width>(id?4:8)||offset>data.length-width)throw new IOException("Invalid EBML integer");long v=id?first:first&(mask-1);for(int i=1;i<width;i++)v=(v<<8)|(data[offset+i]&255);return new Vint(v,width,!id&&v==((1L<<(7*width))-1));}
    public static final class Ts {public final int pid,continuity,payloadOffset;public final boolean start;Ts(int p,int c,int o,boolean s){pid=p;continuity=c;payloadOffset=o;start=s;}}
    public static Ts ts(byte[] data,int offset)throws IOException{if(offset<0||offset>data.length-188||(data[offset]&255)!=0x47)throw new IOException("Invalid TS packet");int a=data[offset+1]&255,b=data[offset+3]&255;if((a&128)!=0)throw new IOException("Transport error");int control=(b>>4)&3;if(control==0||(b&192)!=0)throw new IOException("Unsupported TS packet");int pos=4;if((control&2)!=0){pos+=1+(data[offset+4]&255);if(pos>188||(control==3&&pos==188)||(control==2&&pos!=188))throw new IOException("Invalid adaptation field");}return new Ts(((a&31)<<8)|(data[offset+2]&255),b&15,(control&1)==0?-1:offset+pos,(a&64)!=0);}
}
