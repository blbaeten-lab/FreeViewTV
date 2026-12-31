package com.freeview.tv.proprietary;
import java.io.IOException;
/** Slice-local adaptive context bank; context indices and init values supplied by syntax layer. */
public final class OriginalHevcContextBank {
 private OriginalAvcCabacCore core;
 private final OriginalAvcCabacCore.Context[] contexts;private int transformSkips;
 public OriginalHevcContextBank(OriginalAvcCabacCore core,int[] init,int qp){
  if(core==null||init==null||init.length==0||init.length>1024||qp< -12||qp>51)throw new IllegalArgumentException("context bank");this.core=core;contexts=new OriginalAvcCabacCore.Context[init.length];for(int i=0;i<init.length;i++)contexts[i]=OriginalHevcReconstruction.context(init[i],qp);
 }
 private OriginalAvcCabacCore.Context at(int i){if(i<0||i>=contexts.length)throw new IllegalArgumentException("context index");return contexts[i];}
 int[] snapshot(){int[] a=new int[contexts.length];for(int i=0;i<a.length;i++)a[i]=contexts[i].state()*2+contexts[i].mps();return a;}
 void restart(byte[] payload,int[] a)throws IOException{if(a==null||a.length!=contexts.length)throw new IOException("WPP context snapshot");core=new OriginalAvcCabacCore(payload);for(int i=0;i<a.length;i++)contexts[i]=new OriginalAvcCabacCore.Context(a[i]>>>1,a[i]&1);}
 public int decision(int index)throws IOException{return core.decision(at(index));}
 boolean transformSkip(int index)throws IOException{boolean skip=decision(index)==1;if(skip)transformSkips++;return skip;}
 int transformSkips(){return transformSkips;}
 public int bypass()throws IOException{return core.bypass();}
 public int terminate()throws IOException{return core.terminate();}
 public int state(int i){return at(i).state();}
 public int mps(int i){return at(i).mps();}
 public int lumaMode(int left,int above,int flagContext)throws IOException{return OriginalHevcIntraModes.decode(left,above,decision(flagContext)==1,this::bypass);}
}
