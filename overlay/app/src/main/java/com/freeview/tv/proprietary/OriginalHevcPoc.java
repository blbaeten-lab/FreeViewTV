package com.freeview.tv.proprietary;
import java.io.IOException;
/** Bounded short-term POC LSB reconstruction from the last decoded forward anchor.
 * Supported progressive closed GOPs have all B pictures behind that anchor
 * and P anchors increase by less than one half of the SPS POC modulus. */
final class OriginalHevcPoc {
 private OriginalHevcPoc(){}
 static int resolve(int lsb,int bits,int anchor,boolean b)throws IOException{
  if(bits<4||bits>16||anchor<0||anchor>1000000000)throw new IOException("invalid HEVC POC state");
  int modulus=1<<bits;if(lsb<0||lsb>=modulus)throw new IOException("invalid HEVC POC LSB");
  int prev=Math.floorMod(anchor,modulus);long base=(long)anchor-prev;
  if(lsb<prev&&prev-lsb>=modulus/2)base+=modulus;
  else if(lsb>prev&&lsb-prev>modulus/2)base-=modulus;
  long full=base+lsb;
  if(full<=0||full>1000000000L||(b?full>=anchor:full<=anchor))throw new IOException("unsupported HEVC POC ordering or wrap");
  return(int)full;
 }
}
