package com.freeview.tv.proprietary;
import java.io.IOException;import java.util.*;
/** Sequential WPP decode, importing row-start probability contexts from the
 * previous row after its second CTU. No parallel worker or tile path. */
final class OriginalHevcWavefrontControl{
 private final OriginalHevcContextBank bank;private final List<byte[]> rows;private final int width,ctu;private int[] saved;
 OriginalHevcWavefrontControl(OriginalHevcContextBank bank,List<byte[]> rows,int width,int ctu)throws IOException{
  this.bank=bank;this.rows=rows;this.width=width;this.ctu=ctu;if(rows.size()>1&&width<=ctu)throw new IOException("WPP requires at least two CTU columns");
 }
 void begin(int x,int y)throws IOException{if(rows.size()>1&&x==0&&y>0){int i=y/ctu;if(i>=rows.size()||saved==null)throw new IOException("missing WPP row context");bank.restart(rows.get(i),saved);}}
 void end(int x,int y,boolean finalPicture)throws IOException{
  if(rows.size()<=1)return;
  if(x==ctu)saved=bank.snapshot();
  if(!finalPicture&&x+ctu>=width&&bank.terminate()!=1)throw new IOException("missing WPP end of substream bit");
 }
}
