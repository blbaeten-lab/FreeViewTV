package com.freeview.tv.proprietary;

/** Original raw-frame decoding; outputs packed opaque ARGB pixels. No platform codec calls. */
public final class OriginalVideoDecoder {
    private OriginalVideoDecoder() {}
    private static int pixels(int w,int h){if(w<=0||h<=0||(long)w*h>4096L*2160)throw new IllegalArgumentException("invalid dimensions");return w*h;}
    private static int clamp(int n){return Math.max(0,Math.min(255,n));}
    /** Planar 8-bit I420 (Y, U, V), limited-range BT.601 or BT.709. */
    public static int[] i420(byte[] bytes,int w,int h,boolean bt709){int n=pixels(w,h),cw=(w+1)/2,ch=(h+1)/2,cs=cw*ch;if(bytes==null||bytes.length!=n+2*cs)throw new IllegalArgumentException("invalid I420 frame");int[] out=new int[n];
        convert(bytes,0,bytes,n,bytes,n+cs,w,h,bt709,out);return out;
    }
    /** Convert separate decoder-owned planes without a packed-frame allocation. */
    public static int[] i420Planes(byte[] y,byte[] u,byte[] v,int w,int h,boolean bt709){int n=pixels(w,h),cs=((w+1)/2)*((h+1)/2);if(y==null||u==null||v==null||y.length!=n||u.length!=cs||v.length!=cs)throw new IllegalArgumentException("invalid I420 planes");int[] out=new int[n];convert(y,0,u,0,v,0,w,h,bt709,out);return out;}
    /** Limited-range 10-bit planar I420 to 8-bit opaque display RGB, retaining source precision until final rounding. */
    public static int[] i420Planes10(int[][] planes,int w,int h,boolean bt709){
        int n=pixels(w,h),cw=(w+1)/2,cs=cw*((h+1)/2);
        if(planes==null||planes.length!=3)throw new IllegalArgumentException("invalid Main10 planes");
        for(int i=0;i<3;i++){if(planes[i]==null||planes[i].length!=(i==0?n:cs))throw new IllegalArgumentException("invalid Main10 plane size");for(int v:planes[i])if(v<0||v>1023)throw new IllegalArgumentException("invalid Main10 sample");}
        int[] out=new int[n];int rv=bt709?459:409,gu=bt709?55:100,gv=bt709?136:208,bu=bt709?541:516;
        for(int row=0;row<h;row++)for(int col=0;col<w;col++){int at=row*w+col,c=(row/2)*cw+col/2,u=planes[1][c]-512,v=planes[2][c]-512,l=298*(planes[0][at]-64)+512;
            out[at]=0xff000000|(clamp((l+rv*v)>>10)<<16)|(clamp((l-gu*u-gv*v)>>10)<<8)|clamp((l+bu*u)>>10);}
        return out;
    }
    private static int rgb(int y,int r,int g,int b){int l=298*(y-16)+128;return 0xff000000|(clamp((l+r)>>8)<<16)|(clamp((l+g)>>8)<<8)|clamp((l+b)>>8);}
    private static void convert(byte[] y,int yo,byte[] u,int uo,byte[] v,int vo,int w,int h,boolean bt709,int[] out){int cw=(w+1)/2,rv=bt709?459:409,gu=bt709?55:100,gv=bt709?136:208,bu=bt709?541:516;
        for(int row=0;row<h;row+=2)for(int col=0;col<w;col+=2){int j=(row/2)*cw+col/2,i=row*w+col,uu=(u[uo+j]&255)-128,vv=(v[vo+j]&255)-128;int r=rv*vv,g=-gu*uu-gv*vv,b=bu*uu;out[i]=rgb(y[yo+i]&255,r,g,b);if(col+1<w)out[i+1]=rgb(y[yo+i+1]&255,r,g,b);if(row+1<h){out[i+w]=rgb(y[yo+i+w]&255,r,g,b);if(col+1<w)out[i+w+1]=rgb(y[yo+i+w+1]&255,r,g,b);}}
    }
    /** Uncompressed Windows DIB BGR24/BGRX32 with four-byte row alignment. */
    public static int[] dib(byte[] bytes,int w,int h,int bits,boolean bottomUp){int n=pixels(w,h);if(bits!=24&&bits!=32)throw new IllegalArgumentException("unsupported DIB depth");int bpp=bits/8,stride=(w*bpp+3)&~3;if(bytes==null||bytes.length!=(long)stride*h)throw new IllegalArgumentException("invalid DIB frame");int[] out=new int[n];for(int y=0;y<h;y++)for(int x=0;x<w;x++){int i=(bottomUp?h-1-y:y)*stride+x*bpp;out[y*w+x]=0xff000000|((bytes[i+2]&255)<<16)|((bytes[i+1]&255)<<8)|(bytes[i]&255);}return out;}
}
