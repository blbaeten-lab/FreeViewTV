package com.freeview.tv.proprietary;

import java.io.IOException;
import java.util.Arrays;

/** Spatial reference selection for fully skipped, zero-motion P coding units in one independent slice. */
public final class OriginalHevcSkipMerge {
    private final int width,height,min,columns,regionLog2,refs,max;
    private final int[] grid;
    public OriginalHevcSkipMerge(int width,int height,int min,int regionLog2,int refs,int max){
        if(width<=0||height<=0||(long)width*height>1048576||(min!=8&&min!=16&&min!=32)
                ||width%min!=0||height%min!=0||regionLog2<2||regionLog2>6||refs<1||refs>16||max<1||max>5)
            throw new IllegalArgumentException("skip merge geometry");
        this.width=width;this.height=height;this.min=min;columns=width/min;this.regionLog2=regionLog2;this.refs=refs;this.max=max;
        grid=new int[columns*(height/min)];Arrays.fill(grid,-1);
    }
    private OriginalHevcInterSyntax.Prediction at(int x,int y,int nx,int ny){
        if(nx<0||ny<0||nx>=width||ny>=height)return null;
        if((x>>regionLog2)==(nx>>regionLog2)&&(y>>regionLog2)==(ny>>regionLog2))return null;
        int ref=grid[(ny/min)*columns+nx/min];
        return ref<0?null:OriginalHevcInterSyntax.candidate(OriginalHevcInterSyntax.candidate(ref,0,0),null);
    }
    public int select(int x,int y,int size,int index)throws IOException{
        if(x<0||y<0||x%min!=0||y%min!=0||size<min||size>64||size%min!=0||x>width-size||y>height-size||index<0||index>=max)
            throw new IOException("invalid skip merge leaf");
        var candidates=OriginalHevcSpatialMerge.pWithoutTemporal(max,refs,
                at(x,y,x-1,y+size-1),at(x,y,x+size-1,y-1),at(x,y,x+size,y-1),
                at(x,y,x-1,y+size),at(x,y,x-1,y-1));
        int ref=candidates.get(index).l0.index;
        for(int j=y/min;j<(y+size)/min;j++)for(int i=x/min;i<(x+size)/min;i++){
            int offset=j*columns+i;if(grid[offset]>=0)throw new IOException("overlapping skip merge CU");grid[offset]=ref;
        }
        return ref;
    }
}
