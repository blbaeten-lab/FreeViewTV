package com.freeview.tv.proprietary;
import java.io.IOException;
/** Restricted depth-zero QG (one coding-tree block). With a single independent
 * slice, no tiles/WPP, QG neighbors are outside that CTU, so prediction is the
 * preceding QG QP (or slice initial QP). First coded TU signals delta once. */
final class OriginalHevcQuantGroup {
 private final boolean enabled;private final int depth,context;private int qp,coded,changed;private boolean done;
 OriginalHevcQuantGroup(boolean enabled,int sliceQp,int depth,int context){this.enabled=enabled;this.qp=sliceQp;this.depth=depth;this.context=context;}
 boolean enabled(){return enabled;}int qp(){return qp;}int coded(){return coded;}int changed(){return changed;}
 void begin(){done=false;}
 void resolve(OriginalHevcContextBank bank,boolean residual)throws IOException{
  if(enabled&&residual&&!done){int old=qp;qp=OriginalHevcIdrResidual.deltaQp(bank,qp,depth,context);coded++;if(qp!=old)changed++;done=true;}
 }
}
