package com.freeview.tv.proprietary;
import java.io.IOException;
import java.util.*;
/** Short-term reference picture set syntax, including inter-RPS prediction. */
public final class OriginalHevcShortTermRps {
 public interface Bits { int bit() throws IOException; }
 private final int[] delta; private final boolean[] used;
 private OriginalHevcShortTermRps(int[] d,boolean[] u){delta=d;used=u;}
 public static OriginalHevcShortTermRps empty(){return new OriginalHevcShortTermRps(new int[0],new boolean[0]);}
 public int[] deltas(){return delta.clone();}
 public boolean[] used(){return used.clone();}
 private static int bit(Bits b)throws IOException{int v=b.bit();if(v!=0&&v!=1)throw new IOException("invalid bit");return v;}
 private static int ue(Bits b,int max)throws IOException{int z=0;while(bit(b)==0){if(++z>20)throw new IOException("RPS code overflow");}int n=1;for(int i=0;i<z;i++)n=2*n+bit(b);if(n-1>max)throw new IOException("RPS value limit");return n-1;}
 public static OriginalHevcShortTermRps read(Bits b,List<OriginalHevcShortTermRps> prior,boolean sliceLocal)throws IOException{
  if(b==null||prior==null||prior.size()>64)throw new IOException("RPS configuration");int idx=prior.size();boolean predicted=idx>0&&bit(b)!=0;
  if(!predicted){int n=ue(b,16),p=ue(b,16);if(n+p>16)throw new IOException("RPS size");int[] d=new int[n+p];boolean[] u=new boolean[d.length];int x=0;for(int i=0;i<n;i++){x-=ue(b,32767)+1;d[i]=x;u[i]=bit(b)!=0;}x=0;for(int i=n;i<d.length;i++){x+=ue(b,32767)+1;d[i]=x;u[i]=bit(b)!=0;}return new OriginalHevcShortTermRps(d,u);}
  int distance=sliceLocal?ue(b,idx-1)+1:1;OriginalHevcShortTermRps r=prior.get(idx-distance);if(r==null)throw new IOException("missing predicted RPS");int sign=bit(b),shift=(ue(b,32767)+1)*(sign==0?1:-1);
  TreeMap<Integer,Boolean> neg=new TreeMap<>(Comparator.reverseOrder()),pos=new TreeMap<>();for(int j=0;j<=r.delta.length;j++){boolean use=bit(b)!=0,keep=use||bit(b)!=0;int d=(j==r.delta.length?0:r.delta[j])+shift;if(keep&&d!=0){(d<0?neg:pos).put(d,use);}}
  if(neg.size()+pos.size()>16)throw new IOException("predicted RPS size");int[] d=new int[neg.size()+pos.size()];boolean[] u=new boolean[d.length];int i=0;for(Map<Integer,Boolean> m:Arrays.asList(neg,pos))for(Map.Entry<Integer,Boolean> e:m.entrySet()){d[i]=e.getKey();u[i++]=e.getValue();}return new OriginalHevcShortTermRps(d,u);
 }
 public int[] list(int poc,Set<Integer> available,boolean list1,int count,int[] modification){int[] n=new int[delta.length],p=new int[delta.length];int a=0,b=0;for(int i=0;i<delta.length;i++)if(used[i]){if(delta[i]<0)n[a++]=delta[i];else p[b++]=delta[i];}return OriginalHevcReferenceOrder.list(poc,Arrays.copyOf(n,a),Arrays.copyOf(p,b),available,list1,count,modification);}
}
