package com.elitevision.relinkcheck;

import android.app.Activity;
import android.os.Bundle;
import android.os.Build;
import android.util.Log;
import android.widget.TextView;
import org.videolan.libvlc.LibVLC;
import java.util.ArrayList;

/** Private runtime check harness; same Java code in baseline and modified APK. */
public class RelinkActivity extends Activity {
    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        TextView view = new TextView(this);
        setContentView(view);
        LibVLC lib = null;
        try {
            ArrayList<String> options = new ArrayList<>();
            options.add("--no-video-title-show");
            lib = new LibVLC(this,options);
            String version = LibVLC.version();
            String result = "ABI=" + Build.SUPPORTED_ABIS[0] + " NATIVE_VERSION=" + version;
            Log.i("EliteRelinkCheck", result);
            view.setText(result);
        } catch (Throwable error) {
            String result = "NATIVE_LOAD_FAILURE=" + error.getClass().getName();
            Log.e("EliteRelinkCheck",result,error);
            view.setText(result);
        } finally {
            if (lib != null) lib.release();
        }
    }
}
