package com.freeview.tv;
import android.app.Instrumentation;
import android.content.res.Configuration;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.json.JSONObject;
import static org.junit.Assert.*;
/** Exact movie detail screen using only synthetic already-cached provider metadata. */
@RunWith(AndroidJUnit4.class)
public final class MovieCredits4367Instrumentation {
 private final Instrumentation i=InstrumentationRegistry.getInstrumentation();
 private void back(){long t=SystemClock.uptimeMillis();i.getUiAutomation().injectInputEvent(new KeyEvent(t,t,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_BACK,0),true);i.getUiAutomation().injectInputEvent(new KeyEvent(t,SystemClock.uptimeMillis(),KeyEvent.ACTION_UP,KeyEvent.KEYCODE_BACK,0),true);SystemClock.sleep(400);}
 private boolean visible(String text){for(int n=0;n<12;n++){AccessibilityNodeInfo node=i.getUiAutomation().getRootInActiveWindow();if(node!=null){try{if(!node.findAccessibilityNodeInfosByText(text).isEmpty())return true;}finally{node.recycle();}}SystemClock.sleep(250);}return false;}
 @Test public void actualMovieDetailCreditsAndNoGuessing()throws Exception{
  try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
   scenario.onActivity(a->{
    Configuration tv=new Configuration(a.getResources().getConfiguration());tv.uiMode=(tv.uiMode&~Configuration.UI_MODE_TYPE_MASK)|Configuration.UI_MODE_TYPE_TELEVISION;a.getResources().updateConfiguration(tv,a.getResources().getDisplayMetrics());
    a.stopPlayback3328(false);a.foreground110=true;a.homeOpen=false;a.section="Free Movies";a.category="Free Movies";a.query="";a.home.setVisibility(View.GONE);a.workspace.setVisibility(View.VISIBLE);if(a.settingsPage!=null)a.settingsPage.setVisibility(View.GONE);a.getPreferences(0).edit().putBoolean("autoTrailer3393",false).apply();
    MainActivity.Channel c=new MainActivity.Channel("Synthetic Movie Credits","http://127.0.0.1:9/movie/synthetic/user/100.mp4","Synthetic");
    c.kind128="vod";c.source125="synthetic-credits";c.description="Synthetic synopsis for movie details.";
    JSONObject info=new JSONObject();try{info.put("stream_id","100");info.put("cast","Synthetic Actor One, Synthetic Actor Two");info.put("director","Synthetic Director");}catch(Exception e){throw new AssertionError(e);}
    MovieCredits4367 credits=MovieCredits4367.parse(MainActivity.movieCreditReader4367,info,null,null,"100");
    a.providerDetailsCache3415.put(a.providerKey3415(c),new MainActivity.ProviderDetails3415("","","Synthetic synopsis for movie details.",credits,true));
    a.showTitle124(c,null);
   });
   assertTrue("Cast is visible in actual movie details",visible("Synthetic Actor One"));
   assertTrue("Director is visible in actual movie details",visible("Synthetic Director"));
   assertTrue("Synopsis remains visible",visible("Synthetic synopsis"));
   back();
   scenario.onActivity(a->{
    MainActivity.Channel c=new MainActivity.Channel("Synthetic No Credits","http://127.0.0.1:9/movie/synthetic/user/101.mp4","Synthetic");
    c.kind128="vod";c.source125="synthetic-credits";c.description="Synthetic unavailable credits synopsis.";
    a.providerDetailsCache3415.put(a.providerKey3415(c),new MainActivity.ProviderDetails3415("","","Synthetic unavailable credits synopsis.",MovieCredits4367.EMPTY,true));
    a.showTitle124(c,null);
   });
   assertTrue(visible("Synthetic No Credits"));assertTrue(visible("Synthetic unavailable credits synopsis"));assertFalse("Unavailable cast is not invented",visible("Cast:"));back();
  }
 }
}
