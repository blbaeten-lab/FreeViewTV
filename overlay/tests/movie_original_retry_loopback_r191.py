"""Compile exact resolver against minimal Android JSON symbol stubs.
Tests never exercise JSON paths: synthetic HTTP denies metadata; stubs throw if invoked.
All HTTP probe/resolver logic is actual project code, localhost only."""
from pathlib import Path
import subprocess,tempfile,sys
here=Path(__file__).resolve().parents[1]
root=Path(sys.argv[1]) if len(sys.argv)>1 else here
with tempfile.TemporaryDirectory() as tmp:
 p=Path(tmp)
 stubs={
 'android/util/JsonToken.java':'package android.util; public enum JsonToken{BEGIN_OBJECT,STRING,NUMBER}',
 'android/util/JsonReader.java':'package android.util; public class JsonReader implements AutoCloseable {public JsonReader(java.io.Reader r){throw new AssertionError("JSON not exercised");} public void beginArray(){} public void beginObject(){} public void endObject(){} public boolean hasNext(){return false;} public JsonToken peek(){return null;} public void skipValue(){} public String nextName(){return null;} public String nextString(){return null;} public void close(){}}',
 'org/json/JSONObject.java':'package org.json; public class JSONObject {public JSONObject(String s){throw new AssertionError("JSON not exercised");} public JSONObject optJSONObject(String k){return null;} public String optString(String k,String d){return d;}}'}
 for name,code in stubs.items():f=p/name;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(code)
 src=root/'app/src/main/java'
 deps=src
 if len(sys.argv)>2:deps=str(src)+':'+str(Path(sys.argv[2])/'app/src/main/java')
 subprocess.run(['javac','-sourcepath',str(deps)+':'+tmp,'-d',tmp,str(here/'tests/host-tests/MovieOriginalRetryR192Test.java')],check=True)
 subprocess.run(['java','-ea','-cp',tmp,'com.freeview.tv.MovieOriginalRetryR192Test'],check=True)
