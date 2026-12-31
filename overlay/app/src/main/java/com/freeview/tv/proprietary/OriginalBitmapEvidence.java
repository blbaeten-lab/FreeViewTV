package com.freeview.tv.proprietary;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
/** Bounded evidence for the explicit bundled 64x64 moving demo only, not ordinary playback. */
final class OriginalBitmapEvidence {
 private final byte[][] hashes;private final int width,height;
 OriginalBitmapEvidence(){this(3);}
 OriginalBitmapEvidence(int frames){this(frames,64,64);}
 OriginalBitmapEvidence(int frames,int width,int height){if(!((width==64&&height==64&&(frames==3||frames==6||frames==9||frames==18||frames==23))||(width==1920&&height==1080&&frames==4)||(width==256&&height==192&&frames==5)))throw new IllegalArgumentException("invalid evidence geometry/count");this.width=width;this.height=height;hashes=new byte[frames][];}
 private int count;
 private static MessageDigest sha(){try{return MessageDigest.getInstance("SHA-256");}catch(NoSuchAlgorithmException e){throw new IllegalStateException("Missing SHA-256",e);}}
 synchronized void append(int[] argb){
  if(argb==null||argb.length!=width*height||count>=hashes.length)throw new IllegalArgumentException("unexpected evidence frame");
  MessageDigest frame=sha();
  byte[] row=new byte[width*4];
  for(int y=0;y<height;y++){
   for(int x=0;x<width;x++){int v=argb[y*width+x],i=x*4;if((v>>>24)!=255)throw new IllegalArgumentException("non-opaque evidence frame");row[i]=(byte)(v>>>24);row[i+1]=(byte)(v>>>16);row[i+2]=(byte)(v>>>8);row[i+3]=(byte)v;}
   frame.update(row);
  }
  hashes[count++]=frame.digest();
 }
 synchronized String digest(){
  if(count!=hashes.length)return "incomplete";
  MessageDigest sequence=sha();for(byte[] h:hashes)sequence.update(h);
  byte[] value=sequence.digest();StringBuilder out=new StringBuilder(64);for(byte b:value)out.append(Character.forDigit((b>>4)&15,16)).append(Character.forDigit(b&15,16));return out.toString();
 }
}
