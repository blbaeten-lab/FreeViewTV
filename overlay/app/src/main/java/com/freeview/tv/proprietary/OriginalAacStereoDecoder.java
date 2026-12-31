package com.freeview.tv.proprietary;
import java.io.IOException;
/** Experimental stereo LC decoder using caller-supplied verified codebooks. */
public final class OriginalAacStereoDecoder {
 private final OriginalAacEntropy.Book scale; private final OriginalAacEntropy.Book[] books;
 private final OriginalAacSynthesis left=new OriginalAacSynthesis(),right=new OriginalAacSynthesis();
 private OriginalAacSynthesis.Sequence prevL=OriginalAacSynthesis.Sequence.ONLY_LONG,prevR=prevL;
 private int frequency=-1;
 private final OriginalAacNoise.StateRandom noise=new OriginalAacNoise.StateRandom(0x4363L);
 public OriginalAacStereoDecoder(OriginalAacEntropy.Book scale,OriginalAacEntropy.Book[] books){if(scale==null||books==null||books.length!=12)throw new IllegalArgumentException("AAC books");this.scale=scale;this.books=books.clone();}
 OriginalAacStereoDecoder fork(){
  var copy=new OriginalAacStereoDecoder(scale,books);copy.left.copyFrom(left);copy.right.copyFrom(right);copy.prevL=prevL;copy.prevR=prevR;copy.noise.copyFrom(noise);copy.frequency=frequency;return copy;
 }
 public void reset(){left.reset();right.reset();prevL=OriginalAacSynthesis.Sequence.ONLY_LONG;prevR=prevL;frequency=-1;noise.setSeed(0x4363L);}
 private static boolean legal(OriginalAacSynthesis.Sequence a,OriginalAacSynthesis.Sequence b){return switch(a){case ONLY_LONG,LONG_STOP -> b==OriginalAacSynthesis.Sequence.ONLY_LONG||b==OriginalAacSynthesis.Sequence.LONG_START;case LONG_START -> b==OriginalAacSynthesis.Sequence.EIGHT_SHORT;case EIGHT_SHORT -> b==OriginalAacSynthesis.Sequence.EIGHT_SHORT||b==OriginalAacSynthesis.Sequence.LONG_STOP;};}
 private record Channel(OriginalAacSections.Geometry geometry,double[] spectrum,int[] offsets,OriginalAacTools.Data tools,int[][] sections,int[][] scales){}
 private Channel channel(OriginalAacSections.Bits b,int f,OriginalAacSections.Geometry shared,boolean rightChannel)throws IOException{
  int gain=b.read(8);var g=shared==null?OriginalAacBands.geometry(b,f):shared;int[] offsets=OriginalAacBands.offsets(f,g.shortWindows());
  int[][] sections=OriginalAacSections.sections(b,g);for(int[] row:sections)for(int cb:row)if(cb>11&&cb!=13&&(!rightChannel||shared==null||cb<14)||cb>0&&cb<=11&&books[cb]==null)throw new IOException("Unsupported or missing AAC book");
  int[][] scales=OriginalAacEntropy.scales(b,sections,gain,scale);var tools=OriginalAacTools.read(b,g,offsets);
  int[][] coded=new int[sections.length][];for(int i=0;i<sections.length;i++){coded[i]=sections[i].clone();for(int j=0;j<coded[i].length;j++)if(coded[i][j]>=14)coded[i][j]=0;}
  var pulseOnly=new OriginalAacTools.Data(tools.pulses(),java.util.List.of());
  return new Channel(g,OriginalAacGroupedSpectrum.decodeWithNoise(b,g,coded,scales,offsets,books,pulseOnly,g.maxSfb,noise),offsets,tools,sections,scales);
 }
 private static double[][] reconstructStereo(Channel l,Channel r,boolean[] mask)throws IOException{
  boolean[] ordinary=mask.clone();
  for(Channel c:new Channel[]{l,r}){int size=c.geometry.shortWindows()?128:1024,start=0;int[] lens=c.geometry.groupLengths();for(int g=0;g<lens.length;g++){for(int band=0;band<c.geometry.maxSfb;band++)if(c.sections[g][band]==13)for(int w=start;w<start+lens[g];w++)java.util.Arrays.fill(ordinary,w*size+c.offsets[band],w*size+c.offsets[band+1],false);start+=lens[g];}}int n=r.geometry.shortWindows()?128:1024,w0=0;int[] groups=r.geometry.groupLengths();
  for(int g=0;g<groups.length;g++){for(int b=0;b<r.geometry.maxSfb;b++)if(r.sections[g][b]>=14)for(int w=w0;w<w0+groups[g];w++)java.util.Arrays.fill(ordinary,w*n+r.offsets[b],w*n+r.offsets[b+1],false);w0+=groups[g];}
  double[][] out=OriginalAacSpectral.midSide(l.spectrum,r.spectrum,ordinary);w0=0;
  for(int g=0;g<groups.length;g++){for(int b=0;b<r.geometry.maxSfb;b++){int cb=r.sections[g][b];if(cb==13&&mask[w0*n+r.offsets[b]]&&g<l.sections.length&&b<l.sections[g].length&&l.sections[g][b]==13){double ratio=Math.pow(2,(r.scales[g][b]-l.scales[g][b])/4.0);for(int w=w0;w<w0+groups[g];w++)for(int i=w*n+r.offsets[b];i<w*n+r.offsets[b+1];i++)out[1][i]=out[0][i]*ratio;}if(cb<14)continue;int sf=r.scales[g][b];if(sf< -155||sf>100)throw new IOException("AAC intensity position");double magnitude=Math.pow(2,-sf/4.0);for(int w=w0;w<w0+groups[g];w++)for(int i=w*n+r.offsets[b];i<w*n+r.offsets[b+1];i++){double sign=(cb==15?1:-1)*(mask[i]?-1:1);out[1][i]=out[0][i]*magnitude*sign;}}w0+=groups[g];}
  return out;
 }
 private record Pair(Channel l,Channel r,boolean[] mask){}
 private Pair parse(OriginalAacSections.Bits b,int f)throws IOException{
  if(frequency!=-1&&frequency!=f)throw new IOException("Reset required for rate change");
  boolean[] mask=new boolean[1024];OriginalAacSections.Geometry shared=null;
  if(b.read(1)!=0){shared=OriginalAacBands.geometry(b,f);int ms=b.read(2);if(ms==3)throw new IOException("Reserved mid-side mask");int[] offsets=OriginalAacBands.offsets(f,shared.shortWindows());int n=shared.shortWindows()?128:1024,w0=0;
   for(int group:shared.groupLengths()){for(int band=0;band<shared.maxSfb;band++){boolean enabled=ms==2||ms==1&&b.read(1)!=0;if(enabled)for(int w=w0;w<w0+group;w++)java.util.Arrays.fill(mask,w*n+offsets[band],w*n+offsets[band+1],true);}w0+=group;}}
  return new Pair(channel(b,f,shared,false),channel(b,f,shared,true),mask);
 }
 private double[] render(Pair pair,int f)throws IOException{
  Channel l=pair.l,r=pair.r;boolean[] mask=pair.mask;
  if(!legal(prevL,l.geometry.sequence)||!legal(prevR,r.geometry.sequence))throw new IOException("AAC window transition");
  double[][] spectra=reconstructStereo(l,r,mask);spectra[0]=OriginalAacGroupedSpectrum.applyTns(spectra[0],l.geometry,l.offsets,l.tools,Math.min(l.geometry.maxSfb,OriginalAacBands.tnsBandLimit(f,l.geometry.shortWindows())));spectra[1]=OriginalAacGroupedSpectrum.applyTns(spectra[1],r.geometry,r.offsets,r.tools,Math.min(r.geometry.maxSfb,OriginalAacBands.tnsBandLimit(f,r.geometry.shortWindows())));double[] a=left.synthesize(spectra[0],l.geometry.sequence,l.geometry.shape),c=right.synthesize(spectra[1],r.geometry.sequence,r.geometry.shape),out=new double[2048];
  for(int i=0;i<1024;i++){out[2*i]=a[i];out[2*i+1]=c[i];}prevL=l.geometry.sequence;prevR=r.geometry.sequence;frequency=f;return out;
 }
 /** Channel pair body after ID and instance tag. */
 double[] decodeElement(OriginalAacSections.Bits b,int f)throws IOException{try{return render(parse(b,f),f);}catch(IllegalArgumentException ex){reset();throw new IOException("AAC stereo reconstruction",ex);}}
 public double[] decode(OriginalAacTransport.Unit unit)throws IOException{
  if(unit==null||unit.config.channelConfig!=2)throw new IOException("Stereo LC required");int f=unit.config.frequencyIndex;
  byte[] raw=unit.payload();var b=new OriginalAacSections.Bits(raw,raw.length*8);Pair pair=null;
  try{while(true){int id=b.read(3);if(id==7)break;
   if(id==4||id==6){OriginalAacAncillary.skip(b,id);continue;}
   if(id!=1||pair!=null)throw new IOException("Unsupported stereo element");b.read(4);pair=parse(b,f);
  }
  if(pair==null||b.remaining()>7||b.read(b.remaining())!=0)throw new IOException("AAC block termination");return render(pair,f);
  }catch(IllegalArgumentException ex){reset();throw new IOException("AAC stereo reconstruction",ex);}
 }
}
