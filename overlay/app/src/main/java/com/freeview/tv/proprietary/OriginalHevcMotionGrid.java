package com.freeview.tv.proprietary;

import java.io.IOException;
import java.util.List;

/** Slice-local decoded P motion, bounded min-CU grid, one active reference. */
final class OriginalHevcMotionGrid {
    record Vector(int ref,int x,int y,boolean scaled){Vector(int ref,int x,int y){this(ref,x,y,false);}Vector(int x,int y){this(0,x,y,false);}}
    private static final Vector ZERO=new Vector(0,0);
    private final int width,height,min,columns,region,poc; private final int[] refs;
    private final Vector[] grid;
    private final boolean[] assigned;
    OriginalHevcMotionGrid(int width,int height,int min,int region){
        this(width,height,min,region,false);
    }
    OriginalHevcMotionGrid(int width,int height,int min,int region,boolean fine){
        this(width,height,min,region,fine,0,new int[]{-1});
    }
    OriginalHevcMotionGrid(int width,int height,int min,int region,boolean fine,int poc,int[] refs){
        if(refs==null||refs.length==0||refs.length>16)throw new IllegalArgumentException("reference geometry");this.refs=refs.clone();this.poc=poc;
        if(width<=0||height<=0||(long)width*height>2100000||(min!=8&&min!=16&&min!=32)||width%min!=0||height%min!=0||region<2||region>6)throw new IllegalArgumentException("motion geometry");
        this.width=width;this.height=height;this.min=fine?4:min;this.region=region;columns=width/this.min;grid=new Vector[columns*(height/this.min)];assigned=new boolean[grid.length];
    }
    private Vector at(int x,int y){return x<0||y<0||x>=width||y>=height?null:grid[(y/min)*columns+x/min];}
    private OriginalHevcInterSyntax.Prediction mergeAt(int x,int y,int nx,int ny){
        if(nx<0||ny<0||nx>=width||ny>=height)return null;
        if((x>>region)==(nx>>region)&&(y>>region)==(ny>>region))return null;
        var v=at(nx,ny);
        return v==null?null:OriginalHevcInterSyntax.candidate(OriginalHevcInterSyntax.candidate(v.ref(),v.x(),v.y()),null);
    }
    Vector merge(int x,int y,int n,int max,int index){return mergeRect(x,y,n,n,max,index,false,false);}
    Vector mergeRect(int x,int y,int w,int h,int max,int index,boolean excludeA1,boolean excludeB1){
        var c=OriginalHevcSpatialMerge.pWithoutTemporal(max,refs.length,excludeA1?null:mergeAt(x,y,x-1,y+h-1),excludeB1?null:mergeAt(x,y,x+w-1,y-1),mergeAt(x,y,x+w,y-1),mergeAt(x,y,x-1,y+h),mergeAt(x,y,x-1,y-1)).get(index).l0;
        return new Vector(c.index,c.x,c.y);
    }
    Vector[] mvp(int x,int y,int n){return mvpRect(x,y,n,n);}
    Vector[] mvpRect(int x,int y,int w,int h){return mvpRect(x,y,w,h,0);}
    Vector[] mvpRect(int x,int y,int w,int h,int ref){
        Vector[] aa={at(x-1,y+h),at(x-1,y+h-1)},bb={at(x+w,y-1),at(x+w-1,y-1),at(x-1,y-1)};
        if(refs.length==1){Vector a=first(aa),b=first(bb);if(a==null)return new Vector[]{b==null?ZERO:b,ZERO};return new Vector[]{a,b==null||same(a,b)?ZERO:b};}
        Vector a=direct(aa,ref),b=direct(bb,ref);
        if(a==null)a=scaled(first(aa),ref);
        boolean leftAvailable=first(aa)!=null;
        if(!leftAvailable){if(b!=null)a=b;b=scaled(first(bb),ref);}
        Vector zero=new Vector(ref,0,0);
        if(a==null)return new Vector[]{b==null?zero:b,zero};
        return new Vector[]{a,b==null||same(a,b)?zero:b};
    }
    private static Vector first(Vector[] list){for(Vector v:list)if(v!=null)return v;return null;}
    private static boolean same(Vector a,Vector b){return a.x()==b.x()&&a.y()==b.y();}
    private Vector direct(Vector[] list,int ref){for(Vector v:list)if(v!=null&&refs[v.ref()]==refs[ref])return new Vector(ref,v.x(),v.y());return null;}
    private Vector scaled(Vector v,int ref){if(v==null)return null;if(refs[v.ref()]==refs[ref])return new Vector(ref,v.x(),v.y());var m=OriginalHevcTemporalMerge.project(poc,refs[ref],new OriginalHevcTemporalMerge.Collocated(poc,refs[v.ref()],v.x(),v.y()));return new Vector(ref,m.x,m.y,true);}
    void store(int x,int y,int n,Vector v)throws IOException{
        if(v==null)throw new IOException("motion vector");
        assign(x,y,n,n,v);
    }
    void storeIntra(int x,int y,int n)throws IOException{assign(x,y,n,n,null);}
    void storeRect(int x,int y,int w,int h,Vector v)throws IOException{if(v==null)throw new IOException("motion vector");assign(x,y,w,h,v);}
    private void assign(int x,int y,int w,int h,Vector v)throws IOException{
        if(x<0||y<0||x%min!=0||y%min!=0||w<min||h<min||w>64||h>64||w%min!=0||h%min!=0||x>width-w||y>height-h)throw new IOException("motion leaf");
        for(int j=y/min;j<(y+h)/min;j++)for(int i=x/min;i<(x+w)/min;i++){
            int k=j*columns+i;if(assigned[k])throw new IOException("overlapping motion leaf");assigned[k]=true;grid[k]=v;
        }
    }
}
