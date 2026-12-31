package com.freeview.tv.proprietary;

import android.app.Activity;
import android.os.Bundle;
import android.os.SystemClock;
import android.graphics.Bitmap;
import android.media.AudioTrack;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.view.WindowManager;
import android.widget.*;
import java.io.*;

/** Explicit local-file or range-capable HTTP experiment. Platform APIs are output sinks only, not decoders. */
public final class OriginalOutputActivity extends Activity {
 private static final long LIMIT=64L*1024*1024;
 public static final String EXPERIMENT_HEVC="original_hevc_trial",EXPERIMENT_HLS_DEMO="original_hls_demo",EXPERIMENT_FULL_HD_DEMO="original_fullhd_demo",EXPERIMENT_MULTI_GOP_DEMO="original_multigop_demo",EXPERIMENT_COMPLEX_DEMO="original_complex_demo",EXPERIMENT_MOVING_DEMO="original_moving_demo",EXPERIMENT_MULTIREF_DEMO="original_multiref_demo",EXPERIMENT_WEIGHTED_DEMO="original_weighted_demo",EXPERIMENT_TEMPORAL_DEMO="original_temporal_demo",EXPERIMENT_COMBINED_DEMO="original_combined_demo",EXPERIMENT_B_REORDER_DEMO="original_b_reorder_demo",EXPERIMENT_POC_WRAP_DEMO="original_poc_wrap_demo",EXPERIMENT_FULL_HD_B_DEPTH="original_fullhd_b_depth",EXPERIMENT_WAVE_DEPTH="original_wavefront_depth",EXPERIMENT_TEMPORAL_LAYERS="original_temporal_layers_demo",EXPERIMENT_FLAC_DOWNMIX="original_flac_downmix",EXPERIMENT_FLAC_SURROUND="original_flac_surround",EXPERIMENT_NATIVE_MATH="original_native_math",EXPERIMENT_NATIVE_COLOR="original_native_color",EXPERIMENT_PCM_SURROUND="original_pcm_surround_demo",EXPERIMENT_NATIVE_SAO="original_native_sao",EXPERIMENT_NATIVE_INTRA="original_native_intra",EXPERIMENT_NATIVE_MOTION="original_native_motion",EXPERIMENT_NATIVE_DEMUX="original_native_demux",EXPERIMENT_NATIVE_FLAC="original_native_flac",EXPERIMENT_NATIVE_TS="original_native_ts",EXPERIMENT_NATIVE_AUDIO="original_native_audio";
 private boolean hevc,hlsDemo,fullHdDemo,multiGopDemo,movingDemo,multiRefDemo,weightedDemo,temporalDemo,combinedDemo,bReorderDemo,pocWrapDemo,temporalLayersDemo,flacDownmix,flacSurround,surroundDemo,nativeMathRequested,nativeMathEnabled,nativeColorRequested,pcmSurroundDemo,nativeSaoRequested,nativeIntraRequested,nativeMotionRequested,nativeDemuxRequested,nativeFlacRequested,nativeTsRequested,nativeAudioRequested; private int complexDepth,wideBDepth,waveDepth;
 private volatile java.util.concurrent.atomic.AtomicLong rendered=new java.util.concurrent.atomic.AtomicLong();
 private volatile boolean stop,paused;
 private volatile MediaInput activeInput;
 private final java.util.concurrent.atomic.AtomicLong seekTarget=new java.util.concurrent.atomic.AtomicLong(-1);
 private volatile long positionUs, lastVideoUs, generation, displayedGeometry;
 private volatile OriginalBitmapEvidence bitmapEvidence=newEvidence();
 private Button toggle;
 private ImageView picture;
 private TextView status;
 private final java.util.concurrent.Semaphore pending=new java.util.concurrent.Semaphore(1);
 private Bitmap displayed;
 private static long now(){return SystemClock.elapsedRealtimeNanos()/1000;}
 @Override public void onCreate(Bundle state){super.onCreate(state);
  getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
  hevc=getIntent().getBooleanExtra(EXPERIMENT_HEVC,false);hlsDemo=getIntent().getBooleanExtra(EXPERIMENT_HLS_DEMO,false);fullHdDemo=getIntent().getBooleanExtra(EXPERIMENT_FULL_HD_DEMO,false)&&getIntent().getData()==null;int wide=getIntent().getIntExtra(EXPERIMENT_FULL_HD_B_DEPTH,0);wideBDepth=(hevc||hlsDemo)&&fullHdDemo&&(wide==8||wide==10)?wide:0;multiGopDemo=hlsDemo&&fullHdDemo&&wideBDepth==0&&getIntent().getBooleanExtra(EXPERIMENT_MULTI_GOP_DEMO,false);
  int wave=getIntent().getIntExtra(EXPERIMENT_WAVE_DEPTH,0);waveDepth=(hevc||hlsDemo)&&!fullHdDemo&&getIntent().getData()==null&&(wave==8||wave==10)?wave:0;int requestedDepth=getIntent().getIntExtra(EXPERIMENT_COMPLEX_DEMO,0);complexDepth=waveDepth==0&&(hevc||hlsDemo)&&!fullHdDemo&&getIntent().getData()==null&&(requestedDepth==8||requestedDepth==10)?requestedDepth:0;movingDemo=complexDepth!=0&&getIntent().getBooleanExtra(EXPERIMENT_MOVING_DEMO,false);multiRefDemo=movingDemo&&getIntent().getBooleanExtra(EXPERIMENT_MULTIREF_DEMO,false);weightedDemo=multiRefDemo&&getIntent().getBooleanExtra(EXPERIMENT_WEIGHTED_DEMO,false);temporalDemo=multiRefDemo&&!weightedDemo&&getIntent().getBooleanExtra(EXPERIMENT_TEMPORAL_DEMO,false);combinedDemo=multiRefDemo&&!weightedDemo&&!temporalDemo&&getIntent().getBooleanExtra(EXPERIMENT_COMBINED_DEMO,false);bReorderDemo=(hevc||hlsDemo)&&multiRefDemo&&!weightedDemo&&!temporalDemo&&!combinedDemo&&getIntent().getBooleanExtra(EXPERIMENT_B_REORDER_DEMO,false);pocWrapDemo=bReorderDemo&&getIntent().getBooleanExtra(EXPERIMENT_POC_WRAP_DEMO,false);temporalLayersDemo=bReorderDemo&&!pocWrapDemo&&getIntent().getBooleanExtra(EXPERIMENT_TEMPORAL_LAYERS,false);flacDownmix=getIntent().getBooleanExtra(EXPERIMENT_FLAC_DOWNMIX,false);flacSurround=getIntent().getBooleanExtra(EXPERIMENT_FLAC_SURROUND,false);surroundDemo=(flacDownmix||flacSurround)&&!hevc&&!hlsDemo&&getIntent().getData()==null;pcmSurroundDemo=surroundDemo&&getIntent().getBooleanExtra(EXPERIMENT_PCM_SURROUND,false);nativeMathRequested=(hevc||hlsDemo||surroundDemo)&&getIntent().getData()==null&&getIntent().getBooleanExtra(EXPERIMENT_NATIVE_MATH,false);nativeColorRequested=nativeMathRequested&&getIntent().getBooleanExtra(EXPERIMENT_NATIVE_COLOR,false);nativeSaoRequested=nativeMathRequested&&getIntent().getBooleanExtra(EXPERIMENT_NATIVE_SAO,false);nativeIntraRequested=nativeMathRequested&&getIntent().getBooleanExtra(EXPERIMENT_NATIVE_INTRA,false);nativeMotionRequested=nativeMathRequested&&getIntent().getBooleanExtra(EXPERIMENT_NATIVE_MOTION,false);nativeDemuxRequested=nativeMathRequested&&hevc&&!hlsDemo&&getIntent().getBooleanExtra(EXPERIMENT_NATIVE_DEMUX,false);nativeFlacRequested=nativeMathRequested&&!hlsDemo&&getIntent().getBooleanExtra(EXPERIMENT_NATIVE_FLAC,false);nativeTsRequested=nativeMathRequested&&hlsDemo&&getIntent().getBooleanExtra(EXPERIMENT_NATIVE_TS,false);nativeAudioRequested=nativeMathRequested&&pcmSurroundDemo&&getIntent().getBooleanExtra(EXPERIMENT_NATIVE_AUDIO,false);bitmapEvidence=newEvidence();
  LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(0xff000000);
  status=new TextView(this);status.setTextColor(0xffffffff);status.setText(hlsDemo?"Original HLS synthetic HEVC / AAC demonstration":hevc?"Original HEVC / FLAC experiment":"Original player • MJPEG / limited AVC + FLAC or PCM");root.addView(status);
  picture=new ImageView(this);picture.setScaleType(ImageView.ScaleType.FIT_CENTER);root.addView(picture,new LinearLayout.LayoutParams(-1,0,1));
  toggle=new Button(this);toggle.setText("Pause");toggle.setOnClickListener(v->{paused=!paused;toggle.setText(paused?"Resume":"Pause");});LinearLayout controls=new LinearLayout(this);addControl(controls,toggle);
  Button back=new Button(this);back.setText("−10 s");back.setOnClickListener(v->requestSeek(positionUs-10000000L));if(!hlsDemo)addControl(controls,back);
  Button forward=new Button(this);forward.setText("+10 s");forward.setOnClickListener(v->requestSeek(positionUs+10000000L));if(!hlsDemo)addControl(controls,forward);
  Button restart=new Button(this);restart.setText("Restart");restart.setOnClickListener(v->requestSeek(0));addControl(controls,restart);root.addView(controls);setContentView(root);toggle.requestFocus();
  new Thread(()->{
   try{if(nativeMathRequested){nativeMathEnabled=OriginalHevcNativeMath.enableForPrivateTest();if(!nativeMathEnabled){message("Original native math unavailable");return;}if(nativeColorRequested&&!OriginalHevcNativeMath.enableColorForPrivateTest()){message("Original native color unavailable");return;}if(nativeSaoRequested&&!OriginalHevcNativeMath.enableSaoForPrivateTest()){message("Original native SAO unavailable");return;}if(nativeIntraRequested&&!OriginalHevcNativeMath.enableIntraForPrivateTest()){message("Original native intra unavailable");return;}if(nativeMotionRequested&&!OriginalHevcNativeMath.enableMotionForPrivateTest()){message("Original native motion unavailable");return;}if(nativeDemuxRequested&&!OriginalHevcNativeMath.enableDemuxForPrivateTest()){message("Original native Matroska unavailable");return;}if(nativeFlacRequested&&!OriginalHevcNativeMath.enableFlacForPrivateTest()){message("Original native FLAC unavailable");return;}if(nativeTsRequested&&!OriginalHevcNativeMath.enableTsForPrivateTest()){message("Original native TS unavailable");return;}if(nativeAudioRequested&&!OriginalHevcNativeMath.enableAudioForPrivateTest()){message("Original native audio unavailable");return;}}runMedia();}
   finally{OriginalHevcNativeMath.disable();}
  },"EliteOriginalOutput").start();
 }
 private void addControl(LinearLayout controls,Button button){
  int inset=Math.round(4*getResources().getDisplayMetrics().density);
  button.setAllCaps(false);button.setMinimumWidth(0);button.setMinWidth(0);button.setPadding(inset,0,inset,0);button.setSingleLine(true);
  controls.addView(button,new LinearLayout.LayoutParams(0,-2,1));
 }
 private void requestSeek(long target){seekTarget.set(Math.max(0,Math.min(target,lastVideoUs)));}
 private void message(String s){runOnUiThread(()->{if(!stop)status.setText(s);});}
 private void runMedia(){if(hlsDemo){runLiveDemo();return;}File temp=null;AudioTrack[] track={null};int[] config={0,0};long[] submitted={0},audioOriginUs={0};try{
  android.net.Uri source=getIntent().getData();
  boolean remote=source!=null&&("https".equalsIgnoreCase(source.getScheme())||"http".equalsIgnoreCase(source.getScheme()));
  if(!remote){
  temp=File.createTempFile("elite-original-",".mkv",getCacheDir());
  try(InputStream in=getIntent().getData()==null?getAssets().open(hevc?(waveDepth!=0?"original-hevc-wavefront"+waveDepth+"-demo.mkv":wideBDepth!=0?"original-hevc-fullhd-b"+wideBDepth+"-demo.mkv":complexDepth!=0?"original-hevc-"+(temporalLayersDemo?"temporal-layers":pocWrapDemo?"poc-wrap":bReorderDemo?"b-reorder":combinedDemo?"combined":temporalDemo?"temporal":weightedDemo?"weighted":multiRefDemo?"multiref":movingDemo?"moving":"complex")+complexDepth+"-demo.mkv":fullHdDemo?"original-hevc-fullhd-demo.mkv":"original-hevc-demo.mkv"):surroundDemo?(pcmSurroundDemo?"original-surround-pcm-demo.mkv":"original-surround-flac-demo.mkv"):"original-demo.mkv"):getContentResolver().openInputStream(getIntent().getData());OutputStream out=new FileOutputStream(temp)){
   if(in==null)throw new IOException("No input");byte[] buf=new byte[65536];long total=0;int n;while(!stop&&(n=in.read(buf))!=-1){total+=n;if(total>LIMIT)throw new IOException("File limit 64 MiB");out.write(buf,0,n);}}
  }
  if(stop)return;
  try(MediaInput input=remote?MediaInput.http(java.net.URI.create(source.toString())):MediaInput.file(temp)){
   activeInput=input;if(stop)return;
   if(input.length()>512L*1024*1024)throw new IOException("Experimental input limit 512 MiB");
   OriginalMediaPipeline pipeline=new OriginalMediaPipeline(new MatroskaDemuxer(input),now(),null,hevc);lastVideoUs=pipeline.lastVideoUs();
   OriginalMediaPipeline.Sink sink=new OriginalMediaPipeline.Sink(){
    public void video(long pts,OriginalMjpeg.Frame frame){presentVideo(frame);}
    public void audio(long pts,OriginalFlac.Audio a){if(stop)return;
     var mode=OriginalAudioOutputPolicy.select(pipeline.knownSurround51(),a.channels,flacSurround,flacDownmix);
     if(track[0]==null){
      for(int attempt=0;attempt<2;attempt++){
       int channels=OriginalAudioOutputPolicy.channels(mode),mask=channels==1?AudioFormat.CHANNEL_OUT_MONO:channels==6?AudioFormat.CHANNEL_OUT_5POINT1:AudioFormat.CHANNEL_OUT_STEREO;
       int min=AudioTrack.getMinBufferSize(a.rate,mask,AudioFormat.ENCODING_PCM_16BIT);
       if(min>0){try{track[0]=new AudioTrack(AudioManager.STREAM_MUSIC,a.rate,mask,AudioFormat.ENCODING_PCM_16BIT,Math.max(min,16384),AudioTrack.MODE_STREAM);if(track[0].getState()==AudioTrack.STATE_INITIALIZED){config[0]=a.rate;config[1]=channels;audioOriginUs[0]=pts/1000;track[0].play();break;}}catch(IllegalArgumentException|IllegalStateException ignored){}}
       if(track[0]!=null){track[0].release();track[0]=null;}
       mode=OriginalAudioOutputPolicy.fallback(mode,flacDownmix);
      }
      if(track[0]==null)throw new IllegalStateException("Audio configuration unavailable");
     }
     if(config[0]!=a.rate||config[1]!=a.channels&&!(a.channels==6&&config[1]==2&&flacDownmix&&pipeline.knownSurround51()))throw new IllegalStateException("Audio format changed");
     boolean mix=a.channels==6&&config[1]==2;short[] pcm=mix?OriginalFlacStereoDownmix.mix51(a):a.pcm16();int offset=0;long progress=SystemClock.elapsedRealtime();while(offset<pcm.length&&!stop&&seekTarget.get()<0){int n=track[0].write(pcm,offset,pcm.length-offset,AudioTrack.WRITE_NON_BLOCKING);if(n<0)throw new IllegalStateException("Audio write failed");if(n==0){if(SystemClock.elapsedRealtime()-progress>3000)throw new IllegalStateException("Audio output stalled");SystemClock.sleep(5);continue;}offset+=n;progress=SystemClock.elapsedRealtime();submitted[0]+=n;}

    }};
   final String decoding=(hevc?"Original HEVC / FLAC decoding":"Original decoding")+(remote?" • remote MKV":" • local MKV");
   pipeline.play(now());message(decoding);boolean wasPaused=false;
   boolean completed=false;long drainSince=-1,lastSync=-1;
   while(!stop){long target=seekTarget.getAndSet(-1);if(target>=0){generation++;rendered=new java.util.concurrent.atomic.AtomicLong();displayedGeometry=0;bitmapEvidence=newEvidence();if(track[0]!=null){track[0].release();track[0]=null;}submitted[0]=0;lastSync=-1;positionUs=pipeline.seekUs(target,now());bitmapEvidence=newEvidence();completed=false;drainSince=-1;message(decoding);}if(paused!=wasPaused){if(paused){pipeline.pause(now());if(track[0]!=null)track[0].pause();}else{if(track[0]!=null)track[0].play();pipeline.play(now());}wasPaused=paused;}if(!paused&&!pipeline.ended()){long tick=now();
     if(track[0]!=null&&(lastSync<0||tick-lastSync>=100000)){
      long played=Integer.toUnsignedLong(track[0].getPlaybackHeadPosition());
      if(played>0&&played<=submitted[0]/config[1])pipeline.synchronizeAudio(audioOriginUs[0]+played*1000000L/config[0],tick);
      lastSync=tick;
     }
     pipeline.pump(now(),2,sink);positionUs=pipeline.positionUs(now());}
    if(paused)drainSince=-1;
    if(pipeline.ended()&&!completed&&!paused){if(drainSince<0)drainSince=SystemClock.elapsedRealtime();if((track[0]==null||Integer.toUnsignedLong(track[0].getPlaybackHeadPosition())>=submitted[0]/config[1])&&pending.availablePermits()==1){
      pipeline.pause(now());completed=true;long audioFrames=track[0]==null?0:Integer.toUnsignedLong(track[0].getPlaybackHeadPosition());
      message("Playback complete • "+rendered.get()+" pictures • "+audioFrames+" audio frames • Run "+(generation+1)+geometryLabel()+evidenceLabel()+(surroundDemo?(config[1]==6?" • 5.1 sink":" • Stereo downmix"):"")+" • Restart to replay");
     }else if(SystemClock.elapsedRealtime()-drainSince>5000)throw new IllegalStateException("Audio drain stalled");}
    if(!completed&&!paused&&target>=0)pipeline.play(now());SystemClock.sleep(5);}

  }
 }catch(Exception e){message("Original player: "+(e instanceof IOException?"unsupported or unreadable media":"output unavailable"));}finally{activeInput=null;if(track[0]!=null){try{track[0].release();}catch(RuntimeException ignored){}}if(temp!=null)temp.delete();}}
 private String geometryLabel(){
  long geometry=displayedGeometry;return (fullHdDemo||complexDepth!=0||waveDepth!=0||surroundDemo)?" • "+(geometry>>>32)+"x"+(geometry&0xffffffffL):"";
 }
 private OriginalBitmapEvidence newEvidence(){return waveDepth!=0?new OriginalBitmapEvidence(5,256,192):wideBDepth!=0?new OriginalBitmapEvidence(4,1920,1080):new OriginalBitmapEvidence(temporalLayersDemo?9:pocWrapDemo?23:bReorderDemo?(hlsDemo?9:(positionUs>=1800000L?9:18)):multiRefDemo?6:3);}
 private String evidenceLabel(){return ((movingDemo||wideBDepth!=0||waveDepth!=0)?" • Bitmap SHA256 "+bitmapEvidence.digest():"")+(nativeMathEnabled?" • Native math "+OriginalHevcNativeMath.calls()+" transforms"+(nativeColorRequested?" • "+OriginalHevcNativeMath.colors()+" native color frames":"")+(nativeSaoRequested?" • "+OriginalHevcNativeMath.saoCalls()+" native SAO planes":"")+(nativeIntraRequested?" • "+OriginalHevcNativeMath.intraCalls()+" native intra blocks":"")+(nativeMotionRequested?" • "+OriginalHevcNativeMath.motionCalls()+" native motion blocks":"")+(nativeDemuxRequested?" • "+OriginalHevcNativeMath.demuxCalls()+" native Matroska indexes":"")+(nativeFlacRequested?" • "+OriginalHevcNativeMath.flacCalls()+" native FLAC frames":"")+(nativeTsRequested?" • "+OriginalHevcNativeMath.tsCalls()+" native TS segments":"")+(nativeAudioRequested?" • "+OriginalHevcNativeMath.audioCalls()+" native PCM blocks":""):"");}
 private void presentVideo(OriginalMjpeg.Frame frame){
  if(stop)return;
  // Restricted HEVC and surround demos must report every submitted picture accurately.
  // Allow a bounded UI handoff instead of silently dropping frames when emulator
  // or UI scheduling briefly lags. Older high-rate experimental routes unchanged.
  boolean strict=hevc||hlsDemo||surroundDemo,acquired;
  try{acquired=strict?pending.tryAcquire(750,java.util.concurrent.TimeUnit.MILLISECONDS):pending.tryAcquire();}
  catch(InterruptedException e){Thread.currentThread().interrupt();throw new IllegalStateException("Video output interrupted",e);}
  if(!acquired){if(strict)throw new IllegalStateException("Video output stalled");return;}
  if(stop){pending.release();return;}
  try{long frameGeneration=generation;var frameCounter=rendered;var evidence=bitmapEvidence;Bitmap b=Bitmap.createBitmap(frame.argb,frame.width,frame.height,Bitmap.Config.ARGB_8888);runOnUiThread(()->{try{if(stop||generation!=frameGeneration){b.recycle();return;}displayed=b;picture.setImageBitmap(b);displayedGeometry=((long)frame.width<<32)|(frame.height&0xffffffffL);if(movingDemo||wideBDepth!=0||waveDepth!=0){int w=waveDepth!=0?256:wideBDepth!=0?1920:64,h=waveDepth!=0?192:wideBDepth!=0?1080:64;if(b.getWidth()!=w||b.getHeight()!=h)throw new IllegalArgumentException("unexpected evidence geometry");int[] readback=new int[w*h];b.getPixels(readback,0,w,0,0,w,h);evidence.append(readback);}frameCounter.incrementAndGet();}finally{pending.release();}});}
  catch(RuntimeException e){pending.release();throw e;}
 }
 /** The HLS demonstration ONLY accepts the pinned bundled synthetic segments.
  * This is not a general AAC decoder or an alternate provider playback route. */
 private void runLiveDemo(){
  AudioTrack[] track={null};int[] cfg={0,0};long[] submitted={0},origin={0};
  try(InputStream first=getAssets().open(waveDepth!=0?"original-hls-wavefront"+waveDepth+".ts":wideBDepth!=0?"original-hls-fullhd-b"+wideBDepth+".ts":complexDepth!=0?"original-hls-"+(temporalLayersDemo?"temporal-layers":pocWrapDemo?"poc-wrap":bReorderDemo?"b-reorder":combinedDemo?"combined":temporalDemo?"temporal":weightedDemo?"weighted":multiRefDemo?"multiref":movingDemo?"moving":"complex")+complexDepth+".ts":multiGopDemo?"original-hls-fullhd-multigop.ts":fullHdDemo?"original-hls-fullhd-0.ts":"original-hls-0.ts");InputStream second=multiGopDemo||complexDepth!=0||wideBDepth!=0||waveDepth!=0?null:getAssets().open(fullHdDemo?"original-hls-fullhd-1.ts":"original-hls-1.ts");var demo=new OriginalSyntheticHlsDemo(first,second,fullHdDemo,multiGopDemo,complexDepth,movingDemo,multiRefDemo,weightedDemo,temporalDemo,combinedDemo,bReorderDemo,pocWrapDemo,wideBDepth,waveDepth,temporalLayersDemo)){
   var p=new OriginalLivePresentation(now(),fullHdDemo?64L*1024*1024:2L*1024*1024,false);
   OriginalLivePresentation.Sink sink=new OriginalLivePresentation.Sink(){
    public void discontinuity(long pts){
     if(track[0]!=null){track[0].release();track[0]=null;}submitted[0]=0;
    }
    public void video(long pts,OriginalMjpeg.Frame frame){presentVideo(frame);}
    public void audio(long pts,int rate,int channels,short[] pcm){
     if(stop)return;
     if(track[0]==null){
      int mask=channels==1?AudioFormat.CHANNEL_OUT_MONO:AudioFormat.CHANNEL_OUT_STEREO;
      int min=AudioTrack.getMinBufferSize(rate,mask,AudioFormat.ENCODING_PCM_16BIT);
      if(min<=0)throw new IllegalStateException("Demo audio format unavailable");
      track[0]=new AudioTrack(AudioManager.STREAM_MUSIC,rate,mask,AudioFormat.ENCODING_PCM_16BIT,Math.max(min,16384),AudioTrack.MODE_STREAM);
      if(track[0].getState()!=AudioTrack.STATE_INITIALIZED)throw new IllegalStateException("Demo AudioTrack initialization failed");
      cfg[0]=rate;cfg[1]=channels;origin[0]=pts;track[0].play();
     }
     if(cfg[0]!=rate||cfg[1]!=channels)throw new IllegalStateException("Demo audio format change");
     int offset=0;long progress=SystemClock.elapsedRealtime();
     while(offset<pcm.length&&!stop&&seekTarget.get()<0){
      int n=track[0].write(pcm,offset,pcm.length-offset,AudioTrack.WRITE_NON_BLOCKING);
      if(n<0)throw new IllegalStateException("Demo audio write failed");
      if(n==0){if(SystemClock.elapsedRealtime()-progress>3000)throw new IllegalStateException("Demo audio output stalled");SystemClock.sleep(5);continue;}
      offset+=n;submitted[0]+=n;progress=SystemClock.elapsedRealtime();
     }
    }
   };
   boolean firstRun=true,complete=false,wasPaused=false;long drainSince=-1,lastSync=-1;
   while(!stop){
    if(firstRun||seekTarget.getAndSet(-1)>=0){
     if(!firstRun)generation++;firstRun=false;rendered=new java.util.concurrent.atomic.AtomicLong();displayedGeometry=0;bitmapEvidence=newEvidence();
     if(track[0]!=null){track[0].release();track[0]=null;}submitted[0]=0;complete=false;drainSince=-1;lastSync=-1;
     message("Original HLS synthetic HEVC / AAC decoding");
     var batches=demo.decode(now());long start=now();p.reset(start);
     for(var batch:batches)if(!p.offer(batch,start))throw new IOException("Demo queue capacity");
     p.finish(start);if(!paused)p.play(start);wasPaused=paused;
    }
    if(paused!=wasPaused){if(paused){p.pause(now());if(track[0]!=null)track[0].pause();}else{if(track[0]!=null)track[0].play();p.play(now());}wasPaused=paused;}
    if(!paused&&!complete){
     long tick=now();
     if(track[0]!=null&&(lastSync<0||tick-lastSync>=100000)){
      long played=Integer.toUnsignedLong(track[0].getPlaybackHeadPosition()),presented=origin[0]+played*1000000L/cfg[0];
      if(played>0&&played<=submitted[0]/cfg[1]&&presented<=p.bufferedEndUs())p.synchronizeAudio(presented,tick);lastSync=tick;
     }
     p.pump(now(),3,sink);positionUs=p.positionUs(now());
     if(p.ended(now())){
      if(drainSince<0)drainSince=SystemClock.elapsedRealtime();
      long played=track[0]==null?0:Integer.toUnsignedLong(track[0].getPlaybackHeadPosition());
      if(track[0]!=null&&played>=submitted[0]/cfg[1]&&pending.availablePermits()==1){complete=true;p.pause(now());message("Live demo complete • "+rendered.get()+" pictures • "+played+" audio frames • Run "+(generation+1)+geometryLabel()+evidenceLabel()+" • Restart to replay");}
      else if(SystemClock.elapsedRealtime()-drainSince>5000)throw new IllegalStateException("Demo audio drain stalled");
     }
    }else if(paused)drainSince=-1;
    SystemClock.sleep(5);
   }
  }catch(Exception e){message("Original HLS demo: "+(e instanceof IOException?"synthetic media unavailable":"output unavailable"));}
  finally{if(track[0]!=null)try{track[0].release();}catch(RuntimeException ignored){}}
 }
 @Override protected void onPause(){paused=true;if(toggle!=null)toggle.setText("Resume");super.onPause();}
 @Override protected void onDestroy(){stop=true;MediaInput input=activeInput;if(input!=null)input.cancel();picture.setImageDrawable(null);displayed=null;super.onDestroy();}
}
