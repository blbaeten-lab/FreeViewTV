package com.freeview.tv.proprietary;
import java.util.*;
/** HEVC configuration and access-unit reader. Does not decode compressed pictures. */
public final class OriginalHevcPackets {
 private OriginalHevcPackets(){}
 private static IllegalArgumentException bad(){return new IllegalArgumentException("Invalid HEVC packet or configuration");}
 public static final class Nal {
  public final int type,layer,temporalId; public final byte[] bytes;
  private Nal(byte[] b){if(b.length<2||(b[0]&128)!=0||(b[1]&7)==0)throw bad();bytes=b;type=(b[0]>>1)&63;layer=((b[0]&1)<<5)|((b[1]&255)>>3);temporalId=(b[1]&7)-1;}
  public boolean picture(){return type<32;} public boolean randomAccess(){return type>=16&&type<=21;}
 }
 /** Parse and defensively copy a single complete NAL unit. */
 public static Nal singleNal(byte[] b){if(b==null||b.length>64*1024*1024-4)throw bad();return new Nal(b.clone());}
 public static final class Config {
  public final int lengthSize; public final List<Nal> parameterSets;
  private Config(int n,List<Nal> p){lengthSize=n;parameterSets=Collections.unmodifiableList(p);}
 }
 /** Compare actual parameter-set syntax; only Annex B trailing zero padding may differ. */
 static boolean sameParameterSet(byte[] a,byte[] b){
  int x=a.length,y=b.length;while(x>2&&a[x-1]==0)x--;while(y>2&&b[y-1]==0)y--;
  if(x!=y||x<=2)return false;for(int i=0;i<x;i++)if(a[i]!=b[i])return false;return true;
 }
 private static int u16(byte[] b,int p){return ((b[p]&255)<<8)|(b[p+1]&255);}
 public static Config configuration(byte[] b){if(b==null||b.length<23||b.length>1048576||b[0]!=1)throw bad();int n=(b[21]&3)+1,p=23;List<Nal> out=new ArrayList<>();for(int i=0;i<(b[22]&255);i++){if(b.length-p<3)throw bad();int t=b[p++]&63,count=u16(b,p);p+=2;for(int j=0;j<count;j++){if(b.length-p<2||out.size()>=4096)throw bad();int len=u16(b,p);p+=2;if(len<2||len>b.length-p)throw bad();Nal x=new Nal(Arrays.copyOfRange(b,p,p+len));if(x.type!=t)throw bad();out.add(x);p+=len;}}if(p!=b.length)throw bad();return new Config(n,out);}
 /** Read hvcC from a standard VisualSampleEntry, or fail on malformed bounds. */
 public static Config mp4Configuration(Mp4Demuxer.Track track){if(track==null||!(track.codec.equals("hvc1")||track.codec.equals("hev1")))throw bad();byte[] b=track.sampleDescription;int p=86;Config result=null;while(p<b.length){if(b.length-p<8)throw bad();long n=0;for(int i=0;i<4;i++)n=(n<<8)|(b[p+i]&255);if(n<8||n>b.length-p)throw bad();if(b[p+4]=='h'&&b[p+5]=='v'&&b[p+6]=='c'&&b[p+7]=='C'){if(result!=null)throw bad();result=configuration(Arrays.copyOfRange(b,p+8,p+(int)n));}p+=(int)n;}if(result==null)throw bad();return result;}
 public static List<Nal> accessUnit(byte[] b,int size){if(b==null||b.length>64*1024*1024||size<1||size>4)throw bad();List<Nal> out=new ArrayList<>();int p=0;while(p<b.length){if(b.length-p<size||out.size()>=4096)throw bad();long n=0;for(int i=0;i<size;i++)n=(n<<8)|(b[p++]&255);if(n<2||n>b.length-p)throw bad();out.add(new Nal(Arrays.copyOfRange(b,p,p+(int)n)));p+=(int)n;}if(out.isEmpty())throw bad();return Collections.unmodifiableList(out);}
 public static byte[] annexB(List<Nal> units){if(units==null||units.isEmpty()||units.size()>4096)throw bad();long n=0;for(Nal x:units){if(x==null)throw bad();n+=4L+x.bytes.length;if(n>64*1024*1024)throw bad();}byte[] out=new byte[(int)n];int p=0;for(Nal x:units){out[p+3]=1;p+=4;System.arraycopy(x.bytes,0,out,p,x.bytes.length);p+=x.bytes.length;}return out;}
}
