package com.freeview.tv.proprietary;
import java.io.IOException;
/** CABAC arithmetic foundation: initialization, context decisions, bypass and termination.
 * Input begins at the byte-aligned arithmetic payload, after slice header alignment. */
public final class OriginalAvcCabacCore {
 private final byte[] data;private int pos,range=510,offset;private boolean ended,failed;
 public OriginalAvcCabacCore(byte[] payload)throws IOException{
  if(payload==null||payload.length<2||payload.length>8*1024*1024)throw new IOException("CABAC payload size");data=payload.clone();for(int i=0;i<9;i++)offset=(offset<<1)|bit();if(offset>=510)throw new IOException("CABAC initial offset");
 }
 private int bit()throws IOException{if(pos>=data.length*8){failed=true;throw new IOException("truncated CABAC payload");}int p=pos++;return (data[p>>>3]>>>(7-(p&7)))&1;}
 private void check()throws IOException{if(ended||failed)throw new IOException("CABAC state closed");}
 public int bypass()throws IOException{check();offset=(offset<<1)|bit();if(offset>=range){offset-=range;return 1;}return 0;}
 public int terminate()throws IOException{check();range-=2;if(offset>=range){ended=true;return 1;}while(range<256){range<<=1;offset=(offset<<1)|bit();}return 0;}

 /** A mutable probability context; initialization parameters are supplied by the slice parser. */
 public static final class Context {
  private int state,mps;
  public Context(int state,int mps){if(state<0||state>63||(mps!=0&&mps!=1))throw new IllegalArgumentException("CABAC context");this.state=state;this.mps=mps;}
  public static Context initialize(int m,int n,int qp){if(m< -128||m>127||n< -128||n>127)throw new IllegalArgumentException("CABAC initialization");int pre=Math.max(1,Math.min(126,((m*Math.max(0,Math.min(51,qp)))>>4)+n));return pre<=63?new Context(63-pre,0):new Context(pre-64,1);}
  public int state(){return state;} public int mps(){return mps;}
 }
 private static final int[][] LPS={
 {128,176,208,240},{128,167,197,227},{128,158,187,216},{123,150,178,205},{116,142,169,195},{111,135,160,185},{105,128,152,175},{100,122,144,166},
 {95,116,137,158},{90,110,130,150},{85,104,123,142},{81,99,117,135},{77,94,111,128},{73,89,105,122},{69,85,100,116},{66,80,95,110},
 {62,76,90,104},{59,72,86,99},{56,69,81,94},{53,65,77,89},{51,62,73,85},{48,59,69,80},{46,56,66,76},{43,53,63,72},
 {41,50,59,69},{39,48,56,65},{37,45,54,62},{35,43,51,59},{33,41,48,56},{32,39,46,53},{30,37,43,50},{29,35,41,48},
 {27,33,39,45},{26,31,37,43},{24,30,35,41},{23,28,33,39},{22,27,32,37},{21,26,30,35},{20,24,29,33},{19,23,27,31},
 {18,22,26,30},{17,21,25,28},{16,20,23,27},{15,19,22,25},{14,18,21,24},{14,17,20,23},{13,16,19,22},{12,15,18,21},
 {12,14,17,20},{11,14,16,19},{11,13,15,18},{10,12,15,17},{10,12,14,16},{9,11,13,15},{9,11,12,14},{8,10,12,14},
 {8,9,11,13},{7,9,11,12},{7,9,10,12},{7,8,10,11},{6,8,9,11},{6,7,9,10},{6,7,8,9},{2,2,2,2}};
 private static final int[] NEXT_LPS={0,0,1,2,2,4,4,5,6,7,8,9,9,11,11,12,13,13,15,15,16,16,18,18,19,19,21,21,22,22,23,24,24,25,26,26,27,27,28,29,29,30,30,30,31,32,32,33,33,33,34,34,35,35,35,36,36,36,37,37,37,38,38,63};
 public int decision(Context c)throws IOException{check();if(c==null)throw new IllegalArgumentException("CABAC context");int lps=LPS[c.state][(range>>>6)&3];range-=lps;int result=c.mps;int next=c.state;int nextMps=c.mps;if(offset>=range){result^=1;offset-=range;range=lps;next=NEXT_LPS[c.state];if(c.state==0)nextMps^=1;}else if(c.state<62){next++;}while(range<256){range<<=1;offset=(offset<<1)|bit();}c.state=next;c.mps=nextMps;return result;}
 public int bitsRead(){return pos;}
}
