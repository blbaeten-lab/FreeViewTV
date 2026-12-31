package com.freeview.tv.proprietary;
import java.io.IOException;
/** Experimental mono LC raw-block decoder; caller must supply verified AAC books.
 * Rejects unsupported elements and tools rather than substituting silence. */
public final class OriginalAacMonoDecoder {
 private final OriginalAacEntropy.Book scale; private final OriginalAacEntropy.Book[] books;
 private final OriginalAacSynthesis synthesis=new OriginalAacSynthesis();
 private final OriginalAacNoise.StateRandom noise=new OriginalAacNoise.StateRandom(0x4363L);
 private int frequency=-1;
 public OriginalAacMonoDecoder(OriginalAacEntropy.Book scale,OriginalAacEntropy.Book[] books){
  if(scale==null||books==null||books.length!=12)throw new IllegalArgumentException("AAC books");this.scale=scale;this.books=books.clone();
 }
 OriginalAacMonoDecoder fork(){
  var copy=new OriginalAacMonoDecoder(scale,books);copy.synthesis.copyFrom(synthesis);copy.noise.copyFrom(noise);copy.frequency=frequency;return copy;
 }
 public void reset(){synthesis.reset();frequency=-1;noise.setSeed(0x4363L);}
 private record Channel(OriginalAacSections.Geometry geometry,double[] spectrum){}
 private Channel parse(OriginalAacSections.Bits b,int f)throws IOException{
  if(frequency!=-1&&frequency!=f)throw new IOException("Reset required for rate change");
  int gain=b.read(8);var geometry=OriginalAacBands.geometry(b,f);
  int[] offsets=OriginalAacBands.offsets(f,geometry.shortWindows());
  int[][] sections=OriginalAacSections.sections(b,geometry);
  for(int[] row:sections)for(int cb:row)if(cb>11&&cb!=13||cb>0&&cb<=11&&books[cb]==null)throw new IOException("Unsupported or missing AAC book");
  int[][] scales=OriginalAacEntropy.scales(b,sections,gain,scale);
  var tools=OriginalAacTools.read(b,geometry,offsets);
  return new Channel(geometry,OriginalAacGroupedSpectrum.decodeWithNoise(b,geometry,sections,scales,offsets,books,tools,Math.min(geometry.maxSfb,OriginalAacBands.tnsBandLimit(f,geometry.shortWindows())),noise));
 }
 private double[] render(Channel channel,int f)throws IOException{
  var g=channel.geometry;try{double[] pcm=synthesis.synthesize(channel.spectrum,g.sequence,g.shape);frequency=f;return pcm;}catch(IllegalArgumentException ex){throw new IOException("AAC synthesis",ex);}
 }
 /** Element body after ID and instance tag, for fixed multichannel layouts. */
 double[] decodeElement(OriginalAacSections.Bits b,int f)throws IOException{return render(parse(b,f),f);}
 public double[] decode(OriginalAacTransport.Unit unit)throws IOException{
  if(unit==null||unit.config.channels!=1)throw new IOException("Mono LC required");
  int f=unit.config.frequencyIndex;byte[] payload=unit.payload();var b=new OriginalAacSections.Bits(payload,payload.length*8);Channel channel=null;
  while(true){int id=b.read(3);if(id==7)break;
   if(id==4||id==6){OriginalAacAncillary.skip(b,id);continue;}
   if(id!=0||channel!=null)throw new IOException("Unsupported AAC element");
   b.read(4);channel=parse(b,f);
  }
  if(channel==null||b.remaining()>7||b.read(b.remaining())!=0)throw new IOException("AAC block termination");return render(channel,f);
 }
}
