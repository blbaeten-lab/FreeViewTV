package com.freeview.tv.proprietary;
import java.io.IOException;
import java.util.Arrays;
/** Experimental fixed-layout AAC-LC 3.0, 4.0, 5.0 and 5.1.
 * Output order FL, FR, FC, [LFE], [BC or BL, BR]. Rejects PCE/custom layouts,
 * coupling and layout changes. No platform audio device is opened here. */
final class OriginalAacMultichannelDecoder {
 private final OriginalAacBookSet books;
 private OriginalAacMonoDecoder[] mono;private OriginalAacStereoDecoder[] stereo;
 private int config=-1,frequency=-1;private int[] tags;private boolean failed;
 OriginalAacMultichannelDecoder(OriginalAacBookSet books){this.books=books;reset();}
 OriginalAacMultichannelDecoder fork(){
  var copy=new OriginalAacMultichannelDecoder(books);copy.config=config;copy.frequency=frequency;copy.failed=failed;
  if(tags!=null){copy.tags=tags.clone();copy.mono=new OriginalAacMonoDecoder[mono.length];copy.stereo=new OriginalAacStereoDecoder[stereo.length];
   for(int i=0;i<mono.length;i++){if(mono[i]!=null)copy.mono[i]=mono[i].fork();if(stereo[i]!=null)copy.stereo[i]=stereo[i].fork();}
  }
  return copy;
 }
 void reset(){mono=null;stereo=null;tags=null;config=frequency=-1;failed=false;}
 private static int[] layout(int c)throws IOException{return switch(c){case 3->new int[]{0,1};case 4->new int[]{0,1,0};case 5->new int[]{0,1,1};case 6->new int[]{0,1,1,3};default->throw new IOException("Unsupported fixed AAC multichannel layout");};}
 double[] decode(OriginalAacTransport.Unit u)throws IOException{
  if(failed)throw new IOException("AAC multichannel requires reset");
  try{
   int c=u.config.channelConfig,f=u.config.frequencyIndex;int[] types=layout(c);
   if(config<0){config=c;frequency=f;mono=new OriginalAacMonoDecoder[types.length];stereo=new OriginalAacStereoDecoder[types.length];tags=new int[types.length];Arrays.fill(tags,-1);for(int i=0;i<types.length;i++)if(types[i]==1)stereo[i]=books.stereo();else mono[i]=books.mono();}
   else if(config!=c||frequency!=f)throw new IOException("AAC multichannel configuration changed");
   byte[] payload=u.payload();var b=new OriginalAacSections.Bits(payload,payload.length*8);double[][] out=new double[types.length][];int i=0;boolean[][] seen=new boolean[4][16];
   while(true){int id=b.read(3);if(id==7)break;if(id==4||id==6){OriginalAacAncillary.skip(b,id);continue;}
    if(i>=types.length||id!=types[i])throw new IOException("Unsupported AAC multichannel element order");int tag=b.read(4);if(seen[id][tag]||(tags[i]!=-1&&tags[i]!=tag))throw new IOException("AAC channel tag changed or repeated");seen[id][tag]=true;tags[i]=tag;
    out[i]=id==1?stereo[i].decodeElement(b,f):mono[i].decodeElement(b,f);i++;
   }
   if(i!=types.length||b.remaining()>7||b.read(b.remaining())!=0)throw new IOException("AAC multichannel termination");
   double[] pcm=new double[c*1024];for(int j=0;j<1024;j++){int p=j*c;pcm[p]=out[1][2*j];pcm[p+1]=out[1][2*j+1];pcm[p+2]=out[0][j];if(c==4)pcm[p+3]=out[2][j];else if(c>=5){int rear=c==6?4:3;pcm[p+rear]=out[2][2*j];pcm[p+rear+1]=out[2][2*j+1];if(c==6)pcm[p+3]=out[3][j];}}
   return pcm;
  }catch(IOException|RuntimeException ex){failed=true;throw new IOException("AAC multichannel decode failed; reset required",ex);}
 }
}
