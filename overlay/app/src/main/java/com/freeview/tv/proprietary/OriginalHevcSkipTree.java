package com.freeview.tv.proprietary;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Bounded coding-tree traversal for skip-only CTUs including inferred picture-edge splits. */
public final class OriginalHevcSkipTree {
    public interface Bins {
        default void beginCtu(int x,int y)throws IOException{}
        default void endCtu(int x,int y,boolean finalPicture)throws IOException{}
        int split(int context) throws IOException;
        int skip(int context) throws IOException;
        int terminate() throws IOException;
        /** Consume skip merge syntax immediately after cu_skip_flag, before the next CU. */
        default void merge(int x,int y,int size) throws IOException {}
        default void nonSkip(int x,int y,int size) throws IOException {throw new IOException("non-skip CU is not supported");}
    }
    public record Leaf(int x, int y, int size) {}
    public record Result(List<Leaf> leaves, int splitNodes, int boundarySplits) {
        public Result { leaves=List.copyOf(leaves); }
    }
    private final int width,height,min,ctu,columns,rows;
    private final int[] depths;
    private final boolean[] skipped;
    private final Bins bins;
    private final List<Leaf> leaves=new ArrayList<>();
    private int splits,boundaries;
    private OriginalHevcSkipTree(int width,int height,int min,int ctu,Bins bins) {
        if ((min!=8&&min!=16&&min!=32)||(ctu!=16&&ctu!=32&&ctu!=64)||ctu<min
                || width<min||height<min||width%min!=0||height%min!=0
                || (long)width*height>2100000||bins==null)throw new IllegalArgumentException("coding-tree geometry");
        this.width=width;this.height=height;this.min=min;this.ctu=ctu;this.bins=bins;
        columns=width/min;rows=height/min;depths=new int[columns*rows];skipped=new boolean[columns*rows];Arrays.fill(depths,-1);
    }
    private static int bit(int value)throws IOException {
        if(value!=0&&value!=1)throw new IOException("invalid coding-tree bin");return value;
    }
    private int depthAt(int column,int row) {
        return column<0||row<0||column>=columns||row>=rows?-1:depths[row*columns+column];
    }
    private boolean skippedAt(int column,int row){
        return column>=0&&row>=0&&column<columns&&row<rows&&skipped[row*columns+column];
    }
    private void node(int x,int y,int size,int depth)throws IOException {
        if(x>=width||y>=height)return;
        boolean edge=x+size>width||y+size>height;
        int column=x/min,row=y/min,left=depthAt(column-1,row),above=depthAt(column,row-1);
        if(size>min&&(edge||bit(bins.split((left>depth?1:0)+(above>depth?1:0)))==1)) {
            if(edge)boundaries++;else splits++;
            int s=size/2;
            node(x,y,s,depth+1);node(x+s,y,s,depth+1);node(x,y+s,s,depth+1);node(x+s,y+s,s,depth+1);
            return;
        }
        if(edge)throw new IOException("incomplete minimum CU");
        boolean skip=bit(bins.skip((skippedAt(column-1,row)?1:0)+(skippedAt(column,row-1)?1:0)))==1;
        if(skip)bins.merge(x,y,size);else bins.nonSkip(x,y,size);
        int units=size/min;
        for(int r=row;r<row+units;r++)for(int c=column;c<column+units;c++){
            int i=r*columns+c;if(depths[i]>=0)throw new IOException("overlapping coding tree");
            depths[i]=depth;skipped[i]=skip;
        }
        leaves.add(new Leaf(x,y,size));
    }
    public static Result read(int width,int height,int min,int ctu,Bins bins)throws IOException {
        OriginalHevcSkipTree tree=new OriginalHevcSkipTree(width,height,min,ctu,bins);
        for(int y=0;y<height;y+=ctu)for(int x=0;x<width;x+=ctu) {
            bins.beginCtu(x,y);tree.node(x,y,ctu,0);
            int expected=x+ctu>=width&&y+ctu>=height?1:0;
            if(bit(bins.terminate())!=expected)throw new IOException("unexpected inter slice termination");bins.endCtu(x,y,expected==1);
        }
        for(int d:tree.depths)if(d<0)throw new IOException("incomplete coding tree");
        return new Result(tree.leaves,tree.splits,tree.boundaries);
    }
}
