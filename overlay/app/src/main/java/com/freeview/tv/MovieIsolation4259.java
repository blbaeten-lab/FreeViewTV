package com.freeview.tv;

import android.app.Activity;
import android.os.Bundle;
import android.view.WindowManager;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;

/** Clean Media3 baseline: no custom transport, cache, URL rewrite, decoder or recovery policy. */
public final class MovieIsolation4259 extends Activity {
 private ExoPlayer engine;
 private PlayerView surface;
 private TextView message;
 private String activeAddress,originalAddress,sourceKey;
 private boolean usingSavedAddress;
 private final android.os.Handler verifiedHandler=new android.os.Handler(android.os.Looper.getMainLooper());
 private long verificationGeneration;
 private boolean retried;
 private volatile boolean closed;
 private boolean recoveryUsed;
 private volatile boolean stopped;
 @Override public void onCreate(Bundle state){
  super.onCreate(state);
  getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
  FrameLayout root=new FrameLayout(this);root.setBackgroundColor(0xff000000);
  surface=new PlayerView(this);root.addView(surface,new FrameLayout.LayoutParams(-1,-1));
  message=new TextView(this);message.setTextColor(0xffffffff);message.setTextSize(18);message.setBackgroundColor(0xdd202020);message.setPadding(24,16,24,16);message.setVisibility(View.GONE);
  FrameLayout.LayoutParams overlay=new FrameLayout.LayoutParams(-1,-2,android.view.Gravity.TOP);root.addView(message,overlay);setContentView(root);
  try{
   String url=getIntent().getStringExtra("url");if(url==null||url.trim().isEmpty()){show("No movie address");return;}
   originalAddress=url.trim();activeAddress=originalAddress;
   sourceKey=MovieSourceMemory4268.key(getIntent().getStringExtra("movieSourceScope4268"),originalAddress);
   String saved=MovieSourceMemory4268.reusable(originalAddress,sourceKey==null?null:getSharedPreferences("verified_movie_sources4268",MODE_PRIVATE).getString(sourceKey,null));
   if(saved!=null){activeAddress=saved;usingSavedAddress=true;}
   androidx.media3.datasource.DefaultHttpDataSource.Factory httpFactory=new androidx.media3.datasource.DefaultHttpDataSource.Factory().setUserAgent(MovieTransport4195.AGENT);
   androidx.media3.datasource.DefaultDataSource.Factory dataFactory=new androidx.media3.datasource.DefaultDataSource.Factory(this,httpFactory);
   engine=new ExoPlayer.Builder(this).setMediaSourceFactory(new androidx.media3.exoplayer.source.DefaultMediaSourceFactory(dataFactory)).build();surface.setPlayer(engine);surface.setUseController(true);
   engine.addListener(new androidx.media3.common.Player.Listener(){
    @Override public void onIsPlayingChanged(boolean playing){long generation=++verificationGeneration;if(!playing||closed||stopped||engine==null||sourceKey==null||activeAddress.equals(originalAddress))return;final String candidate=activeAddress;final long start=engine.getCurrentPosition();verifiedHandler.postDelayed(()->{if(generation!=verificationGeneration||closed||stopped||engine==null||!engine.isPlaying()||!candidate.equals(activeAddress)||engine.getCurrentPosition()-start<1000)return;String verified=MovieSourceMemory4268.reusable(originalAddress,candidate);if(verified!=null)getSharedPreferences("verified_movie_sources4268",MODE_PRIVATE).edit().putString(sourceKey,verified).apply();},2500);}
    @Override public void onPlayerError(PlaybackException error){
    Throwable t=error;int status=0;androidx.media3.datasource.DataSpec spec=null;
    for(int i=0;t!=null&&i<24;i++,t=t.getCause())if(t instanceof androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException){androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException http=(androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException)t;status=http.responseCode;spec=http.dataSpec;break;}
    // Only the current terminal exception may supply HTTP status/address. Previous load errors
    // can belong to recovered segments or another request; never classify an unrelated decoder error as HTTP 404.
    final int code=status;final String requested=spec==null?null:spec.uri.toString();final long offset=spec==null?-1:spec.position;final long length=spec==null?-1:spec.length;
    if(usingSavedAddress&&(code==404||code==410)){usingSavedAddress=false;if(sourceKey!=null)getSharedPreferences("verified_movie_sources4268",MODE_PRIVATE).edit().remove(sourceKey).apply();retryAddress(originalAddress);retried=false;return;}
    if(!recoveryUsed&&(code==404||code==0&&(error.errorCode==PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS||error.errorCode==PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND))){recoveryUsed=true;engine.stop();show("4277 • Checking movie address…");final String original=activeAddress;
     new Thread(()->{MovieAddressRecovery4261.Result result=MovieAddressRecovery4261.resolve(original,getIntent().getStringExtra("movieRefreshApi4193"),getIntent().getStringExtra("movieTitle4265"),code,()->!closed&&!stopped);runOnUiThread(()->{if(closed||stopped||engine==null)return;if(result.address!=null){if(result.confirm){new android.app.AlertDialog.Builder(MovieIsolation4259.this).setTitle("Updated movie source").setMessage(result.detail+"\nPlay this catalog match?").setPositiveButton("Play",(d,w)->retryAddress(result.address)).setNegativeButton("Cancel",(d,w)->show("Movie source unchanged. Press Back to return.")).show();}else retryAddress(result.address);}else {show(MovieAddressRecovery4261.report(original,requested,code,offset,length,retried)+"\n"+result.detail+"\nPress Back to return.");offerManualSource(original);}});},"movie-address-4261").start();return;}
    show(MovieAddressRecovery4261.report(activeAddress,requested,code,offset,length,retried)+"\n"+error.getErrorCodeName()+". Press Back to return.");if(retried&&(code==404||code==410))offerManualSource(originalAddress);
   }});
   engine.setMediaItem(MediaItem.fromUri(activeAddress));engine.prepare();engine.play();
  }catch(RuntimeException e){show("Standard player could not start: "+e.getClass().getSimpleName());}
 }
 private void offerManualSource(String original){
  if(closed||stopped||isFinishing())return;
  new android.app.AlertDialog.Builder(MovieIsolation4259.this).setTitle("Movie source unavailable").setMessage("Try a known working movie address or movie ID and extension from your authorized playlist. Successful replacements are remembered for this playlist entry.")
   .setPositiveButton("Enter address",(d,w)->manualSource(original)).setNegativeButton("Back",null).show();
 }
 private void manualSource(String original){
  android.widget.EditText input=new android.widget.EditText(this);input.setSingleLine(true);input.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_URI);input.setHint("Movie ID.mp4 or https://…");
  android.app.AlertDialog dialog=new android.app.AlertDialog.Builder(MovieIsolation4259.this).setTitle("Movie address").setView(input).setPositiveButton("Play",null).setNegativeButton("Cancel",null).create();
  dialog.setOnShowListener(d->dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{String address=MovieProvider4269.manualAddress(original,getIntent().getStringExtra("movieRefreshApi4193"),input.getText().toString());if(address==null){input.setError("Enter a movie ID and extension or valid HTTP/HTTPS address");return;}dialog.dismiss();retryAddress(address);}));dialog.show();
 }
 private void retryAddress(String address){if(closed||stopped||engine==null)return;verificationGeneration++;retried=true;activeAddress=address;message.setVisibility(View.GONE);engine.setMediaItem(MediaItem.fromUri(activeAddress));engine.prepare();engine.play();}
 private void show(String text){message.setText(text);message.setVisibility(View.VISIBLE);}
 @Override protected void onStart(){super.onStart();stopped=false;}
 @Override protected void onStop(){stopped=true;if(engine!=null)engine.pause();super.onStop();}
 @Override protected void onDestroy(){closed=true;verifiedHandler.removeCallbacksAndMessages(null);if(engine!=null){surface.setPlayer(null);engine.release();engine=null;}super.onDestroy();}
}
