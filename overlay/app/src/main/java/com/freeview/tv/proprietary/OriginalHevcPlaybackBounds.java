package com.freeview.tv.proprietary;
import java.io.IOException;
/** Shared restricted decoder plane-storage policy; not a total Java heap guarantee. */
final class OriginalHevcPlaybackBounds {
 private OriginalHevcPlaybackBounds(){}
 static int references(int width,int height,int reorder,int dpb)throws IOException{
  long pixels=(long)width*height;
  if(width<=0||height<=0||pixels>2100000||reorder<0||dpb<1||dpb>16||reorder>=dpb)throw new IOException("HEVC geometry/DPB bound");
  if(pixels<=1048576)return 8; // Existing low-resolution profile unchanged.
  if(reorder==0)return 2; // Existing wide P-only cap unchanged.
  // New restricted wide B profile: require the coded stream's bounded DPB,
  // at most two reordered pictures and a conservative 96 MiB plane budget.
  // The multiplier includes references, display depth+1 and two work surfaces;
  // motion metadata, objects and the VM itself are outside this plane budget.
  if(dpb>4||reorder>2||6L*pixels*(dpb+reorder+3L)>96L*1024*1024)throw new IOException("wide reordered HEVC DPB/plane bound");
  return dpb;
 }
}
