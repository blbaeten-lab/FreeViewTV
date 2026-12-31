package com.freeview.tv.proprietary;
import java.io.IOException;
import java.util.Arrays;
/** Experimental finite MKV playback pipeline for baseline MJPEG or restricted AVC/HEVC and FLAC or integer PCM.
 * Outputs decoded media at its original timestamp through caller-owned sinks.
 * A caller drives the monotonic clock; no Android output or external codec is required. */
public final class OriginalMediaPipeline {
 public interface Sink {
  void video(long ptsNs,OriginalMjpeg.Frame frame);
  void audio(long ptsNs,OriginalFlac.Audio audio);
 }
 private final OriginalPacketStream video,audio;
 private final OriginalAvcPacketDecoder avc;
 private final OriginalHevcPacketDecoder hevc;
 private final OriginalAacPacketSession aac;
 private boolean failed;
 private int audioPrerollEnd,audioPreroll;
 private final MatroskaDemuxer.Track videoTrack,audioTrack;
 private final long lastVideoNs;
 private final OriginalPlaybackClock clock;
 private OriginalPacketStream.Packet v,a;
 private boolean videoDone,audioDone; private final java.util.ArrayDeque<OriginalHevcPacketDecoder.Timed> decodedVideo=new java.util.ArrayDeque<>();
 public OriginalMediaPipeline(MatroskaDemuxer d,long nowUs)throws IOException {this(d,nowUs,null);}
 /** Explicit experimental AAC opt-in; never loads unverified books automatically. */
 public OriginalMediaPipeline(MatroskaDemuxer d,long nowUs,OriginalAacBookSet books)throws IOException {this(d,nowUs,books,false);}
 /** Explicit research opt-in for the restricted original HEVC packet decoder. */
 public OriginalMediaPipeline(MatroskaDemuxer d,long nowUs,OriginalAacBookSet books,boolean enableHevc)throws IOException {
  MatroskaDemuxer.Track vt=null,at=null;
  for(MatroskaDemuxer.Track t:d.tracks){if(t.type==1&&vt==null)vt=t;else if(t.type==2&&at==null)at=t;}
  if(vt==null||at==null||(!jpeg(vt)&&!vt.codec.equals("V_MPEG4/ISO/AVC")&&!(enableHevc&&vt.codec.equals("V_MPEGH/ISO/HEVC")))||(!OriginalPacketAudio.supports(at)&&!(books!=null&&at.codec.equals("A_AAC"))))throw new IOException("Experimental pipeline requires MJPEG or supported AVC/HEVC and supported audio tracks");
  if(vt.samples.isEmpty()||at.samples.isEmpty())throw new IOException("Empty media track");
  aac=at.codec.equals("A_AAC")?new OriginalAacPacketSession(books,at.codecPrivate):null;
  if(aac!=null){var cfg=OriginalAacTransport.parseConfig(at.codecPrivate);if(cfg.channels!=at.channels||cfg.sampleRate!=at.sampleRate)throw new IOException("AAC track metadata mismatch");}
  long previousAudio=-1;for(MatroskaDemuxer.Packet packet:at.samples){if(packet.ptsNs<0||packet.ptsNs<previousAudio)throw new IOException("Invalid audio timeline");previousAudio=packet.ptsNs;}
  avc=vt.codec.equals("V_MPEG4/ISO/AVC")?new OriginalAvcPacketDecoder(vt.codecPrivate,false):null;
  hevc=vt.codec.equals("V_MPEGH/ISO/HEVC")?new OriginalHevcPacketDecoder(vt.codecPrivate,false):null;
  if(avc!=null||hevc!=null){long previous=-1;for(MatroskaDemuxer.Packet packet:vt.samples){if(packet.ptsNs<0||((hevc==null||!hevc.reordered())&&packet.ptsNs<=previous))throw new IOException("Reordered inter pictures unsupported in this configuration");previous=packet.ptsNs;}if(!vt.samples.get(0).key)throw new IOException("Initial inter keyframe required");}
  videoTrack=vt;audioTrack=at;long last=0;for(MatroskaDemuxer.Packet packet:vt.samples)last=Math.max(last,packet.ptsNs);lastVideoNs=last;
  video=OriginalPacketStream.mkv(d,vt,8*1024*1024,4);audio=OriginalPacketStream.mkv(d,at,4*1024*1024,4);clock=new OriginalPlaybackClock(nowUs);
 }
 String audioCodec(){return audioTrack.codec;}
 boolean knownSurround51(){return OriginalPacketAudio.knownSurround51(audioTrack);}
 private static boolean jpeg(MatroskaDemuxer.Track t){if(t.codec.equals("V_MJPEG"))return true;byte[] p=t.codecPrivate;return t.codec.equals("V_MS/VFW/FOURCC")&&p.length>=40&&Arrays.equals(Arrays.copyOfRange(p,16,20),new byte[]{'M','J','P','G'});}
 public void play(long nowUs){clock.play(nowUs);} public void pause(long nowUs){clock.pause(nowUs);}
 public long positionUs(long nowUs){return clock.position(nowUs);}
 /** Gradually correct wall-clock drift using actual presented audio, not queued samples.
  * Corrections are bounded per observation to avoid abrupt jumps. */
 public long synchronizeAudio(long presentedUs,long nowUs){
  if(presentedUs<0)throw new IllegalArgumentException("audio position");
  long current=clock.position(nowUs);if(!clock.running()||ended())return current;
  long error=presentedUs-current;
  if(error>=-15000&&error<=15000)return current;
  long correction=Math.max(-10000,Math.min(10000,error/4));
  long next=current+correction;clock.audioAnchor(next,nowUs);return next;
 }
 public long lastVideoUs(){return lastVideoNs/1000;}
 /** Seek to a preceding independent video frame. Audio resumes at the first complete
  * packet at or after the frame anchor; no pre-seek buffered packets survive. */
 public long seekUs(long targetUs,long nowUs){
  long targetNs=Math.min(Math.max(0,targetUs),lastVideoUs())*1000;
  int vi=videoTrack.seek(targetNs);if(vi<0)vi=0;
  long anchor=Math.max(0,videoTrack.samples.get(vi).ptsNs);
  int lo=0,hi=audioTrack.samples.size();while(lo<hi){int mid=lo+(hi-lo)/2;if(audioTrack.samples.get(mid).ptsNs<anchor)lo=mid+1;else hi=mid;}int ai=lo;
  clock.seek(anchor/1000,nowUs); // Validate timestamp before resetting decoder state.
  if(avc!=null)avc.reset();if(hevc!=null)hevc.reset();if(aac!=null)aac.reset();audioPreroll=0;audioPrerollEnd=aac!=null&&ai<audioTrack.samples.size()?ai:0;failed=false;video.resetAt(vi);audio.resetAt(audioPrerollEnd>0?0:ai);v=null;a=null;decodedVideo.clear();videoDone=false;audioDone=false;return anchor/1000;
 }
 public boolean ended(){return audioPreroll>=audioPrerollEnd&&videoDone&&audioDone&&v==null&&a==null&&decodedVideo.isEmpty();}
 /** Bounded synchronous pump. Deliver audio/video only when their presentation time is due. */
 public int pump(long nowUs,int budget,Sink sink)throws IOException {
  if(failed)throw new IOException("Pipeline requires seek after failure");
  if(budget<0||budget>64||sink==null)throw new IllegalArgumentException("pump");long us=clock.position(nowUs);if(!clock.running())return 0;long ns=us>Long.MAX_VALUE/1000?Long.MAX_VALUE:us*1000;int n=0;
  try{while(audioPreroll<audioPrerollEnd&&n<budget){audio.fill(1);var packet=audio.poll();if(packet==null)throw new IOException("Missing AAC seek preroll");aac.decode(packet.data,packet.ptsNs/1000);audioPreroll++;n++;}while(n<budget){if(hevc!=null&&hevc.reordered()){
    while(decodedVideo.isEmpty()&&!videoDone&&n<budget){video.fill(1);var packet=video.poll();if(packet==null){if(!video.ended())throw new IOException("HEVC decode queue did not progress");decodedVideo.addAll(hevc.finishOrdered());videoDone=true;}else{decodedVideo.addAll(hevc.decodeOrdered(packet.data,packet.ptsNs));n++;}if(decodedVideo.size()>5)throw new IOException("HEVC presentation queue bound");}
    if(n>=budget)break;
    if(a==null&&!audioDone){audio.fill(1);a=audio.poll();audioDone=a==null&&audio.ended();}
    var picture=decodedVideo.peek();if(picture==null&&a==null)break;
    boolean show=picture!=null&&(a==null||picture.ptsNs()<=a.ptsNs);
    long pts=show?picture.ptsNs():a.ptsNs;if(pts>ns)break;
    if(show){sink.video(pts,decodedVideo.removeFirst().frame());}
    else{sink.audio(a.ptsNs,decodeAudio(a));a=null;}n++;continue;
   }
   if(v==null&&!videoDone){video.fill(1);v=video.poll();videoDone=v==null&&video.ended();}if(a==null&&!audioDone){audio.fill(1);a=audio.poll();audioDone=a==null&&audio.ended();}
   if(v==null&&a==null)break;boolean chooseVideo=v!=null&&(a==null||v.ptsNs<=a.ptsNs);OriginalPacketStream.Packet p=chooseVideo?v:a;if(p.ptsNs>ns)break;
   if(chooseVideo){OriginalMjpeg.Frame frame=hevc!=null?hevc.decode(p.data,p.ptsNs/1000):avc==null?OriginalMjpeg.decode(p.data):avc.decode(p.data,p.ptsNs/1000);sink.video(p.ptsNs,frame);v=null;}else{sink.audio(p.ptsNs,decodeAudio(p));a=null;}n++;
  }return n;}catch(IOException|RuntimeException e){failed=true;throw new IOException("Pipeline failed; seek before retry",e);}
 }
 private OriginalFlac.Audio decodeAudio(OriginalPacketStream.Packet p)throws IOException{
   try{if(aac==null)return OriginalPacketAudio.decode(audioTrack,p.data);
    var f=aac.decode(p.data,p.ptsNs/1000);short[] pcm=OriginalAacPacketSession.pcm16(f.samples());int[] samples=new int[pcm.length];for(int i=0;i<pcm.length;i++)samples[i]=pcm[i];return new OriginalFlac.Audio(f.sampleRate(),f.channels(),16,samples);
   }catch(IllegalArgumentException e){throw new IOException("Invalid audio packet",e);}
 }
}
