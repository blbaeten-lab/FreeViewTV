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
    public static int[] i420Planes10(int[][] planes,int w,int h,boolean bt709){return i420IntPlanes(planes,w,h,10,bt709);}
    /** Convert original 8/10-bit decoder-owned int planes directly. Chroma
     * contributions are shared across the 2x2 pixels that use them, avoiding
     * an intermediate byte copy for Main and repeated chroma math for Main10. */
    public static int[] i420IntPlanes(int[][] planes,int w,int h,int depth,boolean bt709){
        int n=pixels(w,h),cw=(w+1)/2,cs=cw*((h+1)/2);
        if((depth!=8&&depth!=10)||planes==null||planes.length!=3)throw new IllegalArgumentException("invalid I420 int planes");
        int max=(1<<depth)-1;
        for(int i=0;i<3;i++)if(planes[i]==null||planes[i].length!=(i==0?n:cs))throw new IllegalArgumentException("invalid I420 int plane size");
        if(OriginalHevcNativeMath.colorActive())return OriginalHevcNativeMath.color(planes,w,h,depth,bt709);
        for(int[] plane:planes)for(int v:plane)if(v<0||v>max)throw new IllegalArgumentException("invalid I420 int sample");
        int[] out=new int[n],y=planes[0],u=planes[1],v=planes[2];int rv=bt709?459:409,gu=bt709?55:100,gv=bt709?136:208,bu=bt709?541:516;
        int scale=1<<(depth-8),center=128*scale,offset=16*scale,round=128*scale;
        for(int row=0;row<h;row+=2)for(int col=0;col<w;col+=2){
            int c=(row/2)*cw+col/2,i=row*w+col,uu=u[c]-center,vv=v[c]-center;
            int r=rv*vv,g=-gu*uu-gv*vv,b=bu*uu;
            out[i]=intRgb(y[i],r,g,b,offset,round,depth);
            if(col+1<w)out[i+1]=intRgb(y[i+1],r,g,b,offset,round,depth);
            if(row+1<h){out[i+w]=intRgb(y[i+w],r,g,b,offset,round,depth);if(col+1<w)out[i+w+1]=intRgb(y[i+w+1],r,g,b,offset,round,depth);}
        }return out;
    }
    /** Internal strided conformance-window conversion from an already validated private picture. */
    static int[] i420CropArgb(int[][] planes,int sw,int sh,int ox,int oy,int w,int h,int depth,boolean bt709){
        if(sw<=0||sh<=0||(long)sw*sh>16777216L)throw new IllegalArgumentException("invalid coded dimensions");
        int src=sw*sh,n=pixels(w,h);
        if((sw&1)!=0||(sh&1)!=0||(ox&1)!=0||(oy&1)!=0||(w&1)!=0||(h&1)!=0||ox<0||oy<0||ox>sw-w||oy>sh-h||(depth!=8&&depth!=10)||planes==null||planes.length!=3)throw new IllegalArgumentException("invalid I420 crop");
        for(int i=0;i<3;i++)if(planes[i]==null||planes[i].length!=(i==0?src:src/4))throw new IllegalArgumentException("invalid crop plane size");
        int[] out=new int[n],y=planes[0],u=planes[1],v=planes[2];int rv=bt709?459:409,gu=bt709?55:100,gv=bt709?136:208,bu=bt709?541:516;
        int scale=1<<(depth-8),center=128*scale,offset=16*scale,round=128*scale,cw=sw/2,max=(1<<depth)-1;
        for(int row=0;row<h;row+=2)for(int col=0;col<w;col+=2){
            int c=((row+oy)/2)*cw+(col+ox)/2,si=(row+oy)*sw+col+ox,di=row*w+col;
            int a=y[si],b0=y[si+1],c0=y[si+sw],d=y[si+sw+1],cu=u[c],cv=v[c];
            if((a|b0|c0|d|cu|cv)<0||a>max||b0>max||c0>max||d>max||cu>max||cv>max)throw new IllegalArgumentException("invalid I420 crop sample");
            int uu=cu-center,vv=cv-center,r=rv*vv,g=-gu*uu-gv*vv,b=bu*uu;
            out[di]=intRgb(a,r,g,b,offset,round,depth);out[di+1]=intRgb(b0,r,g,b,offset,round,depth);
            out[di+w]=intRgb(c0,r,g,b,offset,round,depth);out[di+w+1]=intRgb(d,r,g,b,offset,round,depth);
        }return out;
    }
    private static int intRgb(int y,int r,int g,int b,int offset,int round,int shift){
        int l=298*(y-offset)+round;return 0xff000000|(clamp((l+r)>>shift)<<16)|(clamp((l+g)>>shift)<<8)|clamp((l+b)>>shift);
    }
    private static int rgb(int y,int r,int g,int b){int l=298*(y-16)+128;return 0xff000000|(clamp((l+r)>>8)<<16)|(clamp((l+g)>>8)<<8)|clamp((l+b)>>8);}
    private static void convert(byte[] y,int yo,byte[] u,int uo,byte[] v,int vo,int w,int h,boolean bt709,int[] out){int cw=(w+1)/2,rv=bt709?459:409,gu=bt709?55:100,gv=bt709?136:208,bu=bt709?541:516;
        for(int row=0;row<h;row+=2)for(int col=0;col<w;col+=2){int j=(row/2)*cw+col/2,i=row*w+col,uu=(u[uo+j]&255)-128,vv=(v[vo+j]&255)-128;int r=rv*vv,g=-gu*uu-gv*vv,b=bu*uu;out[i]=rgb(y[yo+i]&255,r,g,b);if(col+1<w)out[i+1]=rgb(y[yo+i+1]&255,r,g,b);if(row+1<h){out[i+w]=rgb(y[yo+i+w]&255,r,g,b);if(col+1<w)out[i+w+1]=rgb(y[yo+i+w+1]&255,r,g,b);}}
    }
    /** Uncompressed Windows DIB BGR24/BGRX32 with four-byte row alignment. */
    public static int[] dib(byte[] bytes,int w,int h,int bits,boolean bottomUp){int n=pixels(w,h);if(bits!=24&&bits!=32)throw new IllegalArgumentException("unsupported DIB depth");int bpp=bits/8,stride=(w*bpp+3)&~3;if(bytes==null||bytes.length!=(long)stride*h)throw new IllegalArgumentException("invalid DIB frame");int[] out=new int[n];for(int y=0;y<h;y++)for(int x=0;x<w;x++){int i=(bottomUp?h-1-y:y)*stride+x*bpp;out[y*w+x]=0xff000000|((bytes[i+2]&255)<<16)|((bytes[i+1]&255)<<8)|(bytes[i]&255);}return out;}
}
