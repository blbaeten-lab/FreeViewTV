package com.freeview.tv;

import android.app.Instrumentation;
import android.content.Intent;
import android.content.res.Configuration;
import android.app.Dialog;
import android.app.AlertDialog;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import java.util.concurrent.atomic.AtomicInteger;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.SystemClock;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.core.app.ActivityScenario;
import android.util.Log;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Before;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import android.view.KeyEvent;
import android.view.View;
import android.widget.LinearLayout;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import java.io.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Disposable emulator only. No provider, playlist import, subscription or live account. */
@RunWith(AndroidJUnit4.class)
public final class GuideReturnR192Instrumentation {
 private Instrumentation getInstrumentation(){return InstrumentationRegistry.getInstrumentation();}
 private MainActivity a;
 private ActivityScenario<MainActivity> scenario;
 private static void mark(String s){Log.i("EliteProof",s);}
 private void back(){long now=SystemClock.uptimeMillis();assertTrue(getInstrumentation().getUiAutomation().injectInputEvent(new KeyEvent(now,now,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_BACK,0),true));assertTrue(getInstrumentation().getUiAutomation().injectInputEvent(new KeyEvent(now,SystemClock.uptimeMillis(),KeyEvent.ACTION_UP,KeyEvent.KEYCODE_BACK,0),true));SystemClock.sleep(400);}
 private ExoPlayer engine;
 private MainActivity.Channel selected;
 private final AtomicBoolean firstFrame=new AtomicBoolean();
 private void ui(Runnable r){getInstrumentation().runOnMainSync(r);}
 private boolean playing(){
  final AtomicBoolean b=new AtomicBoolean();ui(()->b.set(engine!=null&&engine.isPlaying()));return b.get();
 }
 private void waitPlaying()throws Exception{
  for(int n=0;n<80&&!playing();n++)SystemClock.sleep(100);
  assertTrue("Local generated grayscale clip playing",playing());
 }
 @Before public void setUp()throws Exception{
  Instrumentation i=getInstrumentation();
  mark("launch activity scenario");
  scenario=ActivityScenario.launch(MainActivity.class);
  scenario.onActivity(activity->a=activity);
  mark("activity resumed");
  File f=new File(i.getTargetContext().getCacheDir(),"guide-gray.mp4");
  try(InputStream src=i.getContext().getAssets().open("guide-gray.mp4");OutputStream dst=new FileOutputStream(f)){byte[] buf=new byte[4096];int n;while((n=src.read(buf))>0)dst.write(buf,0,n);}
  mark("seed local video and guide");
  ui(()->{
   // Isolated synthetic rows and guide; no app source or provider is fetched.
   // Force the application's actual TV resource branch on this disposable
   // landscape Android emulator; not a claim of Fire TV hardware.
   Configuration tv=new Configuration(a.getResources().getConfiguration());
   tv.uiMode=(tv.uiMode&~Configuration.UI_MODE_TYPE_MASK)|Configuration.UI_MODE_TYPE_TELEVISION;
   a.getResources().updateConfiguration(tv,a.getResources().getDisplayMetrics());
   assertTrue("Actual TV resource branch",a.television());
   a.stopPlayback3328(false);a.foreground110=true;a.homeOpen=false;a.section="TV Guide";a.category="TV Guide";a.query="";a.firstLivePending3377=false;a.firstLiveReady3377=false;
   a.home.setVisibility(View.GONE);a.workspace.setVisibility(View.VISIBLE);a.side.setVisibility(View.VISIBLE);a.navBar.setVisibility(View.VISIBLE);
   if(a.settingsPage!=null)a.settingsPage.setVisibility(View.GONE);
   a.getPreferences(0).edit().putInt("liveMode293",0).putInt("preview122",0).apply();
   a.dbRows74.clear();a.visible.clear();a.guideEntries101=new HashMap<>();
   long t=System.currentTimeMillis();String[] titles={"Studio One","World News","Nature View","Sport Central","City Life","Classic Cinema","Kitchen Live","Documentary"};
   for(int n=0;n<titles.length;n++){
    MainActivity.Channel c=new MainActivity.Channel(titles[n],n==0?Uri.fromFile(f).toString():"http://127.0.0.1:9/synthetic-"+n+".ts","Synthetic Test");
    c.kind128="live";c.id="test-channel-"+n;c.provider="Local validation";a.dbRows74.add(c);
    ArrayList<MainActivity.GuideEntry101> rows=new ArrayList<>();
    for(int k=0;k<5;k++){MainActivity.GuideEntry101 e=new MainActivity.GuideEntry101(t-900000L+k*1800000L,t+900000L+k*1800000L,titles[n]+" • "+(k==0?"Now":k==1?"Up next":"Later "+k));e.description="Procedural guide validation listing. No provider data.";rows.add(e);}
    a.guideEntries101.put(c.id,rows);
   }
   selected=a.dbRows74.get(0);a.current=selected;a.renderNow74(false);a.applyPreview122();
   engine=new ExoPlayer.Builder(a).build();a.player=engine;a.view.setPlayer(engine);
   engine.addListener(new Player.Listener(){@Override public void onRenderedFirstFrame(){firstFrame.set(true);}});
   engine.setRepeatMode(Player.REPEAT_MODE_ONE);engine.setMediaItem(MediaItem.fromUri(Uri.fromFile(f)));engine.prepare();engine.play();
  });
  mark("player prepared; wait first frame");
  waitPlaying();for(int n=0;n<60&&!firstFrame.get();n++)SystemClock.sleep(100);
  assertTrue("Actual local video output rendered",firstFrame.get());mark("first frame confirmed");
 }
 private void checkMode(int mode)throws Exception{
  mark("enter fullscreen mode "+mode);ui(()->{a.getPreferences(0).edit().putInt("liveMode293",mode).apply();a.renderNow74(false);a.applyPreview122();a.toggle();assertTrue("Entered fullscreen",a.full);
   // Reproduce the observed state: a hidden/collapsed guide subtree survives fullscreen.
   a.side.setLayoutParams(new LinearLayout.LayoutParams(0,0));a.list.setVisibility(View.GONE);a.library.setVisibility(View.GONE);a.guideHeader.setVisibility(View.GONE);
  });
  SystemClock.sleep(3500L);waitPlaying();
  mark("press Back mode "+mode);back();SystemClock.sleep(700);
  ui(()->{
   assertFalse("Back exits fullscreen",a.full);
   assertSame("Same active channel",selected,a.current);assertSame("Same actual player",engine,a.player);assertSame("Same attached player",engine,a.view.getPlayer());
   assertTrue("Guide pane visible",a.side.isShown());assertTrue("Guide pane measured",a.side.getHeight()>0&&a.side.getWidth()>0);
   assertTrue("Player preview visible",a.view.isShown());assertTrue("Visible guide rows retained",a.visible.size()>=1);
   if(mode==3){assertTrue("Spotlight grid visible",a.library.isShown());assertFalse(a.list.isShown());assertFalse(a.guideHeader.isShown());}
   else {assertTrue("Channel rows visible",a.list.isShown());assertFalse(a.library.isShown());assertEquals("Timeline header matches presentation",mode!=1,a.guideHeader.isShown());}
  });waitPlaying();mark("guide + same playback confirmed mode "+mode);
  if(mode==0){
   Bitmap bmp=getInstrumentation().getUiAutomation().takeScreenshot();
   if(bmp!=null)try(OutputStream out=new FileOutputStream(new File(a.getFilesDir(),"firestick-guide-r192.png"))){assertTrue(bmp.compress(Bitmap.CompressFormat.PNG,100,out));}finally{bmp.recycle();}
  }
 }
 private Button button(View root,String label){if(root instanceof Button&&label.contentEquals(((Button)root).getText()))return (Button)root;if(root instanceof ViewGroup){ViewGroup g=(ViewGroup)root;for(int n=0;n<g.getChildCount();n++){Button b=button(g.getChildAt(n),label);if(b!=null)return b;}}return null;}
 private void checkStyledPopup()throws Exception{
  AtomicInteger positive=new AtomicInteger(),negative=new AtomicInteger();final Dialog[] dlg={null};
  ui(()->{dlg[0]=a.new LivePopupR192().setTitle("Program schedule test").setMessage("Synthetic listings").setPositiveButton("Done",(d,w)->positive.incrementAndGet()).setNegativeButton("Cancel",(d,w)->negative.incrementAndGet()).show();assertNotNull(dlg[0]);assertFalse("No generic Android dialog in TV branch",dlg[0] instanceof AlertDialog);assertNotNull(button(dlg[0].getWindow().getDecorView(),"Done"));});
  mark("popup back");back();
  ui(()->{assertFalse("Back closes popup",dlg[0].isShowing());assertEquals("Back is not negative action",0,negative.get());assertEquals(0,positive.get());});
  ui(()->{dlg[0]=a.new LivePopupR192().setTitle("Program schedule test").setMessage("Synthetic listings").setPositiveButton("Done",(d,w)->positive.incrementAndGet()).setNegativeButton("Cancel",(d,w)->negative.incrementAndGet()).show();Button done=button(dlg[0].getWindow().getDecorView(),"Done");assertNotNull(done);done.performClick();assertEquals(1,positive.get());assertEquals(0,negative.get());assertFalse(dlg[0].isShowing());});
 }
 private void checkPlaylistNoTour()throws Exception{
  mark("playlist chooser");ui(()->a.playlistFormats3322());SystemClock.sleep(500);
  AccessibilityNodeInfo node=getInstrumentation().getUiAutomation().getRootInActiveWindow();
  assertNotNull(node);
  try{assertFalse(node.findAccessibilityNodeInfosByText("Xtream Codes").isEmpty());assertFalse(node.findAccessibilityNodeInfosByText("M3U URL").isEmpty());assertTrue("No Tour on playlist chooser",node.findAccessibilityNodeInfosByText("Tour").isEmpty());}finally{node.recycle();}
  back();
 }
 private void checkMovieSearchReturn()throws Exception{
  ui(()->{
   a.section="Free Movies";a.category="Free Movies";a.query="Studio";selected.kind128="vod";
   a.editingSearch462=true;a.searchWindow462=a.getWindow().getAttributes().flags;a.searchBox.setText("Studio");
   a.renderNow74(false);a.settleMediaSearchR192();assertFalse("Result selection accepts search",a.editingSearch462);
   a.toggle();assertTrue("Movie entered fullscreen",a.full);a.searchBox.setVisibility(View.GONE);
  });
  back();SystemClock.sleep(500);
  ui(()->{assertFalse("Movie Back exits fullscreen",a.full);assertEquals("Accepted search remains","Studio",a.query);assertEquals("Search text remains","Studio",a.searchBox.getText().toString());assertTrue("Search field restored",a.searchBox.isShown());assertTrue("Search results retained",a.visible.size()>0);assertFalse("IME not reopened",a.editingSearch462);});
 }
 @Test public void testRepeatedFullscreenBackKeepsActualLocalPlaybackAndGuide()throws Exception{
  mark("begin guide tests");checkMode(0);checkMode(1);checkMode(3);checkMode(0);mark("popup tests");checkStyledPopup();checkPlaylistNoTour();mark("movie search return");checkMovieSearchReturn();mark("all native UI checks passed");
 }
 @After public void tearDown()throws Exception{mark("tear down");if(a!=null)ui(()->a.stopPlayback3328(false));if(scenario!=null)scenario.close();}
}
