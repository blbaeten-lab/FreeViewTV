package com.freeview.tv;
import android.app.Instrumentation;
import android.content.res.Configuration;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicReference;
/** Actual disk M3U import and title dialogs in a disposable emulator; only synthetic data. */
@RunWith(AndroidJUnit4.class)
public final class AuthorizedContentOnlyInstrumentation {
 private final Instrumentation i=InstrumentationRegistry.getInstrumentation();
 private void back(){long t=SystemClock.uptimeMillis();i.getUiAutomation().injectInputEvent(new KeyEvent(t,t,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_BACK,0),true);i.getUiAutomation().injectInputEvent(new KeyEvent(t,SystemClock.uptimeMillis(),KeyEvent.ACTION_UP,KeyEvent.KEYCODE_BACK,0),true);SystemClock.sleep(400);}
 private boolean visible(String text){for(int n=0;n<12;n++){AccessibilityNodeInfo node=i.getUiAutomation().getRootInActiveWindow();if(node!=null){try{if(!node.findAccessibilityNodeInfosByText(text).isEmpty())return true;}finally{node.recycle();}}SystemClock.sleep(250);}return false;}
 private void screen(MainActivity a,String section){a.stopPlayback3328(false);a.foreground110=true;a.homeOpen=false;a.section=section;a.category=section;a.query="";a.home.setVisibility(View.GONE);a.workspace.setVisibility(View.VISIBLE);if(a.settingsPage!=null)a.settingsPage.setVisibility(View.GONE);}
 @Test public void bundledCatalogDisabledAndAuthorizedPlaylistWorks()throws Exception{
  final String addr="http://127.0.0.1:9/fixture.m3u",id="synthetic-credits-disk";
  final String m3u="#EXTM3U\n"+
   "#EXTINF:-1 group-title=\"Movies\" description=\"Synthetic movie synopsis\" cast=\"Local Actor\" director=\"Local Director\",Synthetic Movie\nhttp://127.0.0.1:9/movie/fixture/one/1.mp4\n"+
   "#EXTINF:-1 group-title=\"Series\" description=\"Synthetic series synopsis\" series-cast=\"Show Actor\" cast=\"Episode Actor\",Synthetic Series S01E01\nhttp://127.0.0.1:9/series/fixture/one/2.mp4\n"+
   "#EXTINF:-1 group-title=\"Series\" description=\"Second episode synopsis\" cast=\"Second Actor\",Synthetic Series S01E02\nhttp://127.0.0.1:9/series/fixture/one/3.mp4\n"+
   "#EXTINF:-1 group-title=\"Live\" cast=\"Wrong Scope\",Synthetic Live\nhttp://127.0.0.1:9/live/fixture/one/4.ts\n";
  try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
   AtomicReference<MainActivity> ref=new AtomicReference<>();
   scenario.onActivity(a->{
    ref.set(a);Configuration tv=new Configuration(a.getResources().getConfiguration());tv.uiMode=(tv.uiMode&~Configuration.UI_MODE_TYPE_MASK)|Configuration.UI_MODE_TYPE_TELEVISION;a.getResources().updateConfiguration(tv,a.getResources().getDisplayMetrics());
    a.getPreferences(0).edit().putBoolean("autoTrailer3393",false).putString("epg","http://127.0.0.1:9/guide.xml").apply();
    a.quietImport302=true;
    // Existing beta preferences must not re-enable a bundled/unaudited source.
    a.getPreferences(0).edit().putBoolean("builtin62_0",true).putBoolean("builtin62_2",true).apply();
    for(int index=0;index<3;index++)assertFalse("No bundled sources even with old preferences",a.builtinEnabled62(index));
    MainActivity.Channel oldStarter=new MainActivity.Channel("Legacy unaudited catalog marker","http://127.0.0.1:9/live/unused.ts","Legacy");
    a.builtinEntries62.get(0).add(oldStarter);a.rebuild58();
    assertFalse("Legacy cached catalog is not included",a.channels.contains(oldStarter));
    a.refreshCatalog();a.refreshMedia();
    assertFalse("Bundled catalog fetch cannot begin",a.fetchingUS);
    assertFalse("Bundled media fetch cannot begin",a.fetchingMedia);
    screen(a,"Free Movies");
    try{ArrayList<MainActivity.Channel> memory=a.parsePlaylist(m3u);assertEquals(4,memory.size());assertTrue(memory.get(0).description.contains("Cast: Local Actor"));assertTrue(memory.get(1).description.contains("Episode cast: Episode Actor"));assertEquals("",memory.get(3).description);}catch(Exception e){throw new AssertionError(e);}
   });
   MainActivity a=ref.get();MainActivity.Saved58 target=new MainActivity.Saved58(id,addr,"Synthetic M3U");
   a.importM3Disk81(new ByteArrayInputStream(m3u.getBytes(StandardCharsets.UTF_8)),target,true,addr,addr);
   i.waitForIdleSync();SystemClock.sleep(300);
   ArrayList<MainActivity.Channel> episodes=new ArrayList<>();AtomicReference<MainActivity.Channel> movie=new AtomicReference<>();
   try(SQLiteDatabase db=a.readDb74(id);Cursor rows=db.rawQuery("SELECT kind,name,url,g,description FROM items ORDER BY name",null)){
    assertEquals(4,rows.getCount());
    while(rows.moveToNext()){MainActivity.Channel c=new MainActivity.Channel(rows.getString(1),rows.getString(2),rows.getString(3));c.kind128=rows.getString(0);c.source125=id;c.description=rows.getString(4);
     if("vod".equals(c.kind128)){assertTrue(c.description.contains("Cast: Local Actor"));assertTrue(c.description.contains("Director: Local Director"));movie.set(c);}
     else if("series".equals(c.kind128))episodes.add(c);
     else assertFalse(c.description.contains("Wrong Scope"));
    }
   }
   assertNotNull(movie.get());assertEquals(2,episodes.size());assertTrue(episodes.get(0).description.contains("Cast: Show Actor"));assertTrue(episodes.get(1).description.contains("Episode cast: Second Actor"));
   scenario.onActivity(x->{screen(x,"Free Movies");x.showTitle124(movie.get(),null);});
   assertTrue(visible("Synthetic Movie"));assertTrue(visible("Local Actor"));assertTrue(visible("Local Director"));assertTrue(visible("Synthetic movie synopsis"));back();
   scenario.onActivity(x->{screen(x,"Free Series");x.showSeasons97(episodes.get(0),episodes);});
   assertTrue(visible("Synthetic Series"));assertTrue(visible("Show Actor"));assertTrue(visible("Episode Actor"));assertTrue(visible("Synthetic series synopsis"));back();
   android.util.Log.i("EliteProof","PASS Bundled sources disabled even with legacy settings; actual user playlist disk import and details remain functional");
  }
 }
}
