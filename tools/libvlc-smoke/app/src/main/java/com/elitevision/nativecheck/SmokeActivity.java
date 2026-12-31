package com.elitevision.nativecheck;

import android.app.Activity;
import android.os.Bundle;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.net.Uri;
import org.videolan.libvlc.LibVLC;
import org.videolan.libvlc.Media;
import org.videolan.libvlc.MediaPlayer;
import org.videolan.libvlc.interfaces.IMedia;
import org.videolan.libvlc.util.VLCVideoLayout;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Locale;

public final class SmokeActivity extends Activity {
    private static final String TAG="EliteVlcSmoke";
    private final Handler handler=new Handler(Looper.getMainLooper());
    private VLCVideoLayout layout;
    private LibVLC vlc;
    private Media media;
    private MediaPlayer player;
    private boolean playing,ended,done,h264,aac;
    private int vout,decodedVideo,decodedAudio,displayed,playedAudio;
    private long maxTime;
    private final Runnable sampler=new Runnable(){public void run(){
        if(done)return;
        try{
            sample();
            if(!ended)handler.postDelayed(this,200);
        }catch(Throwable e){fail("native_stats_"+e.getClass().getSimpleName());}
    }};
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        if(!android.os.Process.is64Bit()||!"x86_64".equals(Build.SUPPORTED_ABIS[0])){fail("not_x86_64_emulator_process");return;}
        layout=new VLCVideoLayout(this);setContentView(layout);
        layout.post(()->startSmoke());
        handler.postDelayed(()->fail("timeout"),35000);
    }
    private void startSmoke(){
        if(done)return;
        try{
            File file=new File(getFilesDir(),"synthetic.mp4");
            try(InputStream input=getAssets().open("synthetic.mp4");FileOutputStream output=new FileOutputStream(file)){
                byte[] buffer=new byte[8192];int count;
                while((count=input.read(buffer))!=-1)output.write(buffer,0,count);
            }
            ArrayList<String> opts=new ArrayList<>();
            opts.add("--no-video-title-show");
            vlc=new LibVLC(this,opts);
            Log.i(TAG,"LIBVLC "+LibVLC.version()+" ABI "+Build.SUPPORTED_ABIS[0]);
            media=new Media(vlc,Uri.fromFile(file));
            media.setHWDecoderEnabled(false,false);
            if(!media.parse()){fail("local_media_parse_failed");return;}
            for(int i=0;i<media.getTrackCount();i++){
                IMedia.Track track=media.getTrack(i);if(track==null)continue;
                String description=(String.valueOf(track.codec)+" "+String.valueOf(track.originalCodec)).toLowerCase(Locale.ROOT);
                // JNI exposes codec descriptions plus i_original_fourcc, not literal codec names.
                String fourcc=""+(char)(track.fourcc&255)+(char)((track.fourcc>>>8)&255)+(char)((track.fourcc>>>16)&255)+(char)((track.fourcc>>>24)&255);
                Log.i(TAG,"TRACK type="+track.type+" codec="+description+" fourcc="+fourcc);
                if(track instanceof IMedia.VideoTrack&&(fourcc.equals("avc1")||fourcc.equals("h264")||description.contains("h264")||description.contains("h.264")||description.contains("avc")))h264=true;
                if(track instanceof IMedia.AudioTrack&&(fourcc.equals("mp4a")||fourcc.equals("aac ")||description.contains("aac")))aac=true;
            }
            if(!h264||!aac){fail("expected_h264_aac_tracks_missing");return;}
            player=new MediaPlayer(vlc);
            player.setEventListener(event->{
                if(done)return;
                try{
                    switch(event.type){
                        case MediaPlayer.Event.Playing: playing=true;Log.i(TAG,"PLAYING");break;
                        case MediaPlayer.Event.Vout: vout=Math.max(vout,event.getVoutCount());Log.i(TAG,"VOUT "+event.getVoutCount());break;
                        case MediaPlayer.Event.TimeChanged: maxTime=Math.max(maxTime,event.getTimeChanged());sample();break;
                        case MediaPlayer.Event.EncounteredError: fail("libvlc_encountered_error");break;
                        case MediaPlayer.Event.EndReached:
                            ended=true;sample();
                            if(playing&&vout>0&&maxTime>=3000&&decodedVideo>=10&&displayed>=5&&decodedAudio>0&&h264&&aac){
                                pass();
                            }else fail("insufficient_real_decode_output");
                            break;
                    }
                }catch(Throwable e){fail("event_"+e.getClass().getSimpleName());}
            });
            player.attachViews(layout,null,false,false);
            player.setMedia(media);
            player.play();
            handler.post(sampler);
        }catch(Throwable error){fail("start_"+error.getClass().getSimpleName());}
    }
    private void sample(){
        if(media==null)return;
        IMedia.Stats stats=media.getStats();
        if(stats!=null){
            decodedVideo=Math.max(decodedVideo,stats.decodedVideo);
            decodedAudio=Math.max(decodedAudio,stats.decodedAudio);
            displayed=Math.max(displayed,stats.displayedPictures);
            playedAudio=Math.max(playedAudio,stats.playedAbuffers);
        }
    }
    private String facts(){
        return "{\"abi\":\""+Build.SUPPORTED_ABIS[0]+"\",\"playing\":"+playing+",\"endReached\":"+ended+",\"vout\":"+vout+",\"timeMs\":"+maxTime+",\"decodedVideo\":"+decodedVideo+",\"decodedAudio\":"+decodedAudio+",\"displayedPictures\":"+displayed+",\"playedAudioBuffers\":"+playedAudio+",\"h264\":"+h264+",\"aac\":"+aac+"}";
    }
    private void pass(){if(done)return;done=true;handler.removeCallbacksAndMessages(null);Log.i(TAG,"PASS "+facts());}
    private void fail(String why){if(done)return;done=true;handler.removeCallbacksAndMessages(null);Log.e(TAG,"FAIL "+why+" "+facts());}
    @Override protected void onDestroy(){
        handler.removeCallbacksAndMessages(null);
        if(!done)fail("activity_destroyed_before_completion");
        if(player!=null){player.setEventListener(null);player.stop();player.detachViews();player.release();}
        if(media!=null)media.release();
        if(vlc!=null)vlc.release();
        super.onDestroy();
    }
}
