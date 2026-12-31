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
 public static final String EXPERIMENT_HEVC="original_hevc_trial";
 private boolean hevc;
 private volatile java.util.concurrent.atomic.AtomicLong rendered=new java.util.concurrent.atomic.AtomicLong();
 private volatile boolean stop,paused;
 private volatile MediaInput activeInput;
 private final java.util.concurrent.atomic.AtomicLong seekTarget=new java.util.concurrent.atomic.AtomicLong(-1);
 private volatile long positionUs, lastVideoUs, generation;
 private Button toggle;
 private ImageView picture;
 private TextView status;
 private final java.util.concurrent.Semaphore pending=new java.util.concurrent.Semaphore(1);
 private Bitmap displayed;
 private static long now(){return SystemClock.elapsedRealtimeNanos()/1000;}
 @Override public void onCreate(Bundle state){super.onCreate(state);
  getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
  hevc=getIntent().getBooleanExtra(EXPERIMENT_HEVC,false);
  LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(0xff000000);
  status=new TextView(this);status.setTextColor(0xffffffff);status.setText(hevc?"Original HEVC / FLAC experiment":"Original player • MJPEG / limited AVC + FLAC or PCM");root.addView(status);
  picture=new ImageView(this);picture.setScaleType(ImageView.ScaleType.FIT_CENTER);root.addView(picture,new LinearLayout.LayoutParams(-1,0,1));
  toggle=new Button(this);toggle.setText("Pause");toggle.setOnClickListener(v->{paused=!paused;toggle.setText(paused?"Resume":"Pause");});LinearLayout controls=new LinearLayout(this);addControl(controls,toggle);
  Button back=new Button(this);back.setText("−10 s");back.setOnClickListener(v->requestSeek(positionUs-10000000L));addControl(controls,back);
  Button forward=new Button(this);forward.setText("+10 s");forward.setOnClickListener(v->requestSeek(positionUs+10000000L));addControl(controls,forward);
  Button restart=new Button(this);restart.setText("Restart");restart.setOnClickListener(v->requestSeek(0));addControl(controls,restart);root.addView(controls);setContentView(root);toggle.requestFocus();
  new Thread(this::runMedia,"EliteOriginalOutput").start();
 }
 private void addControl(LinearLayout controls,Button button){
  int inset=Math.round(4*getResources().getDisplayMetrics().density);
  button.setAllCaps(false);button.setMinimumWidth(0);button.setMinWidth(0);button.setPadding(inset,0,inset,0);button.setSingleLine(true);
  controls.addView(button,new LinearLayout.LayoutParams(0,-2,1));
 }
 private void requestSeek(long target){seekTarget.set(Math.max(0,Math.min(target,lastVideoUs)));}
 private void message(String s){runOnUiThread(()->{if(!stop)status.setText(s);});}
 private void runMedia(){File temp=null;AudioTrack[] track={null};int[] config={0,0};long[] submitted={0},audioOriginUs={0};try{
  android.net.Uri source=getIntent().getData();
  boolean remote=source!=null&&("https".equalsIgnoreCase(source.getScheme())||"http".equalsIgnoreCase(source.getScheme()));
  if(!remote){
  temp=File.createTempFile("elite-original-",".mkv",getCacheDir());
  try(InputStream in=getIntent().getData()==null?getAssets().open(hevc?"original-hevc-demo.mkv":"original-demo.mkv"):getContentResolver().openInputStream(getIntent().getData());OutputStream out=new FileOutputStream(temp)){
   if(in==null)throw new IOException("No input");byte[] buf=new byte[65536];long total=0;int n;while(!stop&&(n=in.read(buf))!=-1){total+=n;if(total>LIMIT)throw new IOException("File limit 64 MiB");out.write(buf,0,n);}}
  }
  if(stop)return;
  try(MediaInput input=remote?MediaInput.http(java.net.URI.create(source.toString())):MediaInput.file(temp)){
   activeInput=input;if(stop)return;
   if(input.length()>512L*1024*1024)throw new IOException("Experimental input limit 512 MiB");
   OriginalMediaPipeline pipeline=new OriginalMediaPipeline(new MatroskaDemuxer(input),now(),null,hevc);lastVideoUs=pipeline.lastVideoUs();
   OriginalMediaPipeline.Sink sink=new OriginalMediaPipeline.Sink(){
    public void video(long pts,OriginalMjpeg.Frame frame){if(stop||!pending.tryAcquire())return;try{long frameGeneration=generation;var frameCounter=rendered;Bitmap b=Bitmap.createBitmap(frame.argb,frame.width,frame.height,Bitmap.Config.ARGB_8888);runOnUiThread(()->{try{if(stop||generation!=frameGeneration){b.recycle();return;}displayed=b;picture.setImageBitmap(b);frameCounter.incrementAndGet();}finally{pending.release();}});}catch(RuntimeException e){pending.release();throw e;}}
    public void audio(long pts,OriginalFlac.Audio a){if(stop)return;if(a.channels!=1&&a.channels!=2)throw new IllegalStateException("Only mono/stereo output supported");
     if(track[0]==null){int mask=a.channels==1?AudioFormat.CHANNEL_OUT_MONO:AudioFormat.CHANNEL_OUT_STEREO;int min=AudioTrack.getMinBufferSize(a.rate,mask,AudioFormat.ENCODING_PCM_16BIT);if(min<=0)throw new IllegalStateException("Audio configuration unavailable");track[0]=new AudioTrack(AudioManager.STREAM_MUSIC,a.rate,mask,AudioFormat.ENCODING_PCM_16BIT,Math.max(min,16384),AudioTrack.MODE_STREAM);if(track[0].getState()!=AudioTrack.STATE_INITIALIZED)throw new IllegalStateException("Audio initialization failed");config[0]=a.rate;config[1]=a.channels;audioOriginUs[0]=pts/1000;track[0].play();}
     if(config[0]!=a.rate||config[1]!=a.channels)throw new IllegalStateException("Audio format changed");short[] pcm=a.pcm16();int offset=0;long progress=SystemClock.elapsedRealtime();while(offset<pcm.length&&!stop&&seekTarget.get()<0){int n=track[0].write(pcm,offset,pcm.length-offset,AudioTrack.WRITE_NON_BLOCKING);if(n<0)throw new IllegalStateException("Audio write failed");if(n==0){if(SystemClock.elapsedRealtime()-progress>3000)throw new IllegalStateException("Audio output stalled");SystemClock.sleep(5);continue;}offset+=n;progress=SystemClock.elapsedRealtime();submitted[0]+=n;}
    }};
   final String decoding=(hevc?"Original HEVC / FLAC decoding":"Original decoding")+(remote?" • remote MKV":" • local MKV");
   pipeline.play(now());message(decoding);boolean wasPaused=false;
   boolean completed=false;long drainSince=-1,lastSync=-1;
   while(!stop){long target=seekTarget.getAndSet(-1);if(target>=0){generation++;rendered=new java.util.concurrent.atomic.AtomicLong();if(track[0]!=null){track[0].release();track[0]=null;}submitted[0]=0;lastSync=-1;positionUs=pipeline.seekUs(target,now());completed=false;drainSince=-1;message(decoding);}if(paused!=wasPaused){if(paused){pipeline.pause(now());if(track[0]!=null)track[0].pause();}else{if(track[0]!=null)track[0].play();pipeline.play(now());}wasPaused=paused;}if(!paused&&!pipeline.ended()){long tick=now();
     if(track[0]!=null&&(lastSync<0||tick-lastSync>=100000)){
      long played=Integer.toUnsignedLong(track[0].getPlaybackHeadPosition());
      if(played>0&&played<=submitted[0]/config[1])pipeline.synchronizeAudio(audioOriginUs[0]+played*1000000L/config[0],tick);
      lastSync=tick;
     }
     pipeline.pump(now(),2,sink);positionUs=pipeline.positionUs(now());}
    if(paused)drainSince=-1;
    if(pipeline.ended()&&!completed&&!paused){if(drainSince<0)drainSince=SystemClock.elapsedRealtime();if((track[0]==null||Integer.toUnsignedLong(track[0].getPlaybackHeadPosition())>=submitted[0]/config[1])&&pending.availablePermits()==1){
      pipeline.pause(now());completed=true;long audioFrames=track[0]==null?0:Integer.toUnsignedLong(track[0].getPlaybackHeadPosition());
      message("Playback complete • "+rendered.get()+" pictures • "+audioFrames+" audio frames • Run "+(generation+1)+" • Restart to replay");
     }else if(SystemClock.elapsedRealtime()-drainSince>5000)throw new IllegalStateException("Audio drain stalled");}
    if(!completed&&!paused&&target>=0)pipeline.play(now());SystemClock.sleep(5);}

  }
 }catch(Exception e){message("Original player: "+(e instanceof IOException?"unsupported or unreadable media":"output unavailable"));}finally{activeInput=null;if(track[0]!=null){try{track[0].release();}catch(RuntimeException ignored){}}if(temp!=null)temp.delete();}}
 @Override protected void onPause(){paused=true;if(toggle!=null)toggle.setText("Resume");super.onPause();}
 @Override protected void onDestroy(){stop=true;MediaInput input=activeInput;if(input!=null)input.cancel();picture.setImageDrawable(null);displayed=null;super.onDestroy();}
}
