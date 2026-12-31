package com.freeview.tv.proprietary;

import java.io.IOException;
import java.util.List;

/** Slice-local decoded P motion, bounded min-CU grid, short-term references and optional preserved collocated motion. */
final class OriginalHevcMotionGrid {
    record Vector(int ref,int x,int y,boolean scaled,boolean temporal){Vector(int ref,int x,int y,boolean scaled){this(ref,x,y,scaled,false);}Vector(int ref,int x,int y){this(ref,x,y,false,false);}Vector(int x,int y){this(0,x,y,false,false);}}
    private static final Vector ZERO=new Vector(0,0);
    private final int width,height,min,columns,region,poc,ctu; private final int[] refs; private final Snapshot colocated;
    private final Vector[] grid;
    private final boolean[] assigned;
    OriginalHevcMotionGrid(int width,int height,int min,int region){
        this(width,height,min,region,false);
    }
    OriginalHevcMotionGrid(int width,int height,int min,int region,boolean fine){
        this(width,height,min,region,fine,0,new int[]{-1});
    }
    OriginalHevcMotionGrid(int width,int height,int min,int region,boolean fine,int poc,int[] refs){
        this(width,height,min,region,fine,poc,refs,16,null);
    }
    OriginalHevcMotionGrid(int width,int height,int min,int region,boolean fine,int poc,int[] refs,int ctu,Snapshot colocated){
        if(ctu!=16&&ctu!=32&&ctu!=64)throw new IllegalArgumentException("CTU geometry");this.ctu=ctu;this.colocated=colocated;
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
        var a1=excludeA1?null:mergeAt(x,y,x-1,y+h-1);var b1=excludeB1?null:mergeAt(x,y,x+w-1,y-1);
        var b0=mergeAt(x,y,x+w,y-1);var a0=mergeAt(x,y,x-1,y+h);var b2=mergeAt(x,y,x-1,y-1);
        var vector=temporal(x,y,w,h,0);
        var tm=vector==null?null:OriginalHevcInterSyntax.candidate(OriginalHevcInterSyntax.candidate(0,vector.x(),vector.y()),null);
        var c=OriginalHevcSpatialMerge.pWithTemporal(max,refs.length,tm,a1,b1,b0,a0,b2).get(index).l0;
        boolean selected=vector!=null&&index==OriginalHevcSpatialMerge.prefix(max,refs.length,0,a1,b1,b0,a0,b2).size();
        return new Vector(c.index,c.x,c.y,false,selected);
    }
    Vector[] mvp(int x,int y,int n){return mvpRect(x,y,n,n);}
    Vector[] mvpRect(int x,int y,int w,int h){return mvpRect(x,y,w,h,0);}
    Vector[] mvpRect(int x,int y,int w,int h,int ref){
        Vector[] aa={at(x-1,y+h),at(x-1,y+h-1)},bb={at(x+w,y-1),at(x+w-1,y-1),at(x-1,y-1)};
        if(refs.length==1)return fill(first(aa),first(bb),x,y,w,h,ref);
        Vector a=direct(aa,ref),b=direct(bb,ref);
        if(a==null)a=scaled(first(aa),ref);
        boolean leftAvailable=first(aa)!=null;
        if(!leftAvailable){if(b!=null)a=b;b=scaled(first(bb),ref);}
        return fill(a,b,x,y,w,h,ref);
    }
    private Vector[] fill(Vector a,Vector b,int x,int y,int w,int h,int ref){
        if(a==null){a=b;b=null;}
        else if(b!=null&&same(a,b))b=null;
        if(b==null){Vector t=temporal(x,y,w,h,ref);if(a==null)a=t;else b=t;}
        Vector zero=new Vector(ref,0,0);
        return new Vector[]{a==null?zero:a,b==null?zero:b};
    }
    static final class Snapshot {
        final int w,h,columns,poc;final OriginalHevcTemporalMerge.Collocated[] cells,second;
        Snapshot(int w,int h,int poc,OriginalHevcTemporalMerge.Collocated[] cells){this(w,h,poc,cells,null);}
        Snapshot(int w,int h,int poc,OriginalHevcTemporalMerge.Collocated[] cells,OriginalHevcTemporalMerge.Collocated[] second){this.w=w;this.h=h;this.poc=poc;columns=(w+15)/16;this.cells=cells;this.second=second;}
        OriginalHevcTemporalMerge.Collocated at(int x,int y,boolean currentList1,boolean noFuture,boolean collocatedL0){
            if(x<0||y<0||x>=w||y>=h)return null;
            int index=(y/16)*columns+x/16;var a=cells[index];var b=second==null?null:second[index];
            if(a==null)return b;if(b==null)return a;
            return (noFuture?currentList1:collocatedL0)?b:a;
        }
    }
    Snapshot snapshot(){
        int cols=(width+15)/16,rows=(height+15)/16;
        var cells=new OriginalHevcTemporalMerge.Collocated[cols*rows];
        for(int y=0;y<rows;y++)for(int x=0;x<cols;x++){
            var v=at(x*16,y*16);if(v!=null)cells[y*cols+x]=new OriginalHevcTemporalMerge.Collocated(poc,refs[v.ref()],v.x(),v.y());
        }
        return new Snapshot(width,height,poc,cells);
    }
    private Vector temporal(int x,int y,int w,int h,int ref){
        if(colocated==null)return null;
        int brX=x+w,brY=y+h;
        boolean noFuture=true;for(int r:refs)if(r>poc){noFuture=false;break;}
        var v=brX<width&&brY<height&&brY/ctu==y/ctu?colocated.at(brX,brY,false,noFuture,true):null;
        if(v==null)v=colocated.at(x+w/2,y+h/2,false,noFuture,true);
        if(v==null)return null;
        var m=OriginalHevcTemporalMerge.project(poc,refs[ref],v);
        return new Vector(ref,m.x,m.y,false,true);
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
