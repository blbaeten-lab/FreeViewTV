package com.freeview.tv;
import java.util.concurrent.atomic.AtomicLong;
/** Search/category scope for admission of NEW network work, not cancellation of an active download. */
final class PosterScope4194 {
 private final AtomicLong scope=new AtomicLong();
 long ticket(){return scope.get();}
 void advance(){scope.incrementAndGet();}
 boolean admits(boolean poster,long ticket){return !poster||scope.get()==ticket;}
}
