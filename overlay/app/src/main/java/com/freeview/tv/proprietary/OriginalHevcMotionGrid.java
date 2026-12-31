package com.freeview.tv.proprietary;

import java.io.IOException;
import java.util.List;

/** Slice-local decoded P motion, bounded min-CU grid, one active reference. */
final class OriginalHevcMotionGrid {
    record Vector(int x,int y){}
    private static final Vector ZERO=new Vector(0,0);
    private final int width,height,min,columns,region;
    private final Vector[] grid;
    private final boolean[] assigned;
    OriginalHevcMotionGrid(int width,int height,int min,int region){
        if(width<=0||height<=0||(long)width*height>2100000||(min!=8&&min!=16&&min!=32)||width%min!=0||height%min!=0||region<2||region>6)throw new IllegalArgumentException("motion geometry");
        this.width=width;this.height=height;this.min=min;this.region=region;columns=width/min;grid=new Vector[columns*(height/min)];assigned=new boolean[grid.length];
    }
    private Vector at(int x,int y){return x<0||y<0||x>=width||y>=height?null:grid[(y/min)*columns+x/min];}
    private OriginalHevcInterSyntax.Prediction mergeAt(int x,int y,int nx,int ny){
        if(nx<0||ny<0||nx>=width||ny>=height)return null;
        if((x>>region)==(nx>>region)&&(y>>region)==(ny>>region))return null;
        var v=at(nx,ny);
        return v==null?null:OriginalHevcInterSyntax.candidate(OriginalHevcInterSyntax.candidate(0,v.x(),v.y()),null);
    }
    Vector merge(int x,int y,int n,int max,int index){
        var c=OriginalHevcSpatialMerge.pWithoutTemporal(max,1,mergeAt(x,y,x-1,y+n-1),mergeAt(x,y,x+n-1,y-1),mergeAt(x,y,x+n,y-1),mergeAt(x,y,x-1,y+n),mergeAt(x,y,x-1,y-1)).get(index).l0;
        return new Vector(c.x,c.y);
    }
    Vector[] mvp(int x,int y,int n){
        // Same-list/same-reference spatial candidates, A0/A1 then B0/B1/B2.
        Vector a=at(x-1,y+n);if(a==null)a=at(x-1,y+n-1);
        Vector b=at(x+n,y-1);if(b==null)b=at(x+n-1,y-1);if(b==null)b=at(x-1,y-1);
        if(a==null)return new Vector[]{b==null?ZERO:b,ZERO};
        return new Vector[]{a,b==null||b.equals(a)?ZERO:b};
    }
    void store(int x,int y,int n,Vector v)throws IOException{
        if(v==null)throw new IOException("motion vector");
        assign(x,y,n,v);
    }
    void storeIntra(int x,int y,int n)throws IOException{assign(x,y,n,null);}
    private void assign(int x,int y,int n,Vector v)throws IOException{
        if(x<0||y<0||x%min!=0||y%min!=0||n<min||n>64||n%min!=0||x>width-n||y>height-n)throw new IOException("motion leaf");
        for(int j=y/min;j<(y+n)/min;j++)for(int i=x/min;i<(x+n)/min;i++){
            int k=j*columns+i;if(assigned[k])throw new IOException("overlapping motion leaf");assigned[k]=true;grid[k]=v;
        }
    }
}
