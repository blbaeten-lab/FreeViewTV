package com.freeview.tv.proprietary;
import java.util.concurrent.atomic.AtomicReference;
public final class OriginalHevc4364R174Test{
 public static void main(String[] args)throws Exception{
  if(OriginalHevcNativeMath.active())throw new AssertionError("native default enabled");
  if(args.length==0){OriginalHevcNativeMath.disable();System.out.println("PASS R174: default original decoder remains Java; native scoped tests run with isolated library.");return;}
  if(!OriginalHevcNativeMath.enableForPrivateTest())throw new AssertionError("native enable failed");
  OriginalHevcReconstruction.inverse(new int[16],4,8,false);if(OriginalHevcNativeMath.calls()!=1)throw new AssertionError("native call not recorded");
  AtomicReference<Throwable> error=new AtomicReference<>();
  Thread t=new Thread(()->{try{
   if(OriginalHevcNativeMath.active()||OriginalHevcNativeMath.calls()!=0)throw new AssertionError("native leaked across workers");
   if(!OriginalHevcNativeMath.enableForPrivateTest()||!OriginalHevcNativeMath.active())throw new AssertionError("worker native opt-in failed");
   OriginalHevcNativeMath.disable();if(OriginalHevcNativeMath.active())throw new AssertionError("worker disable failed");
  }catch(Throwable e){error.set(e);}});
  t.start();t.join();
  if(error.get()!=null)throw new AssertionError(error.get());
  if(!OriginalHevcNativeMath.active()||OriginalHevcNativeMath.calls()!=1)throw new AssertionError("worker disabled parent");
  OriginalHevcNativeMath.disable();
  if(OriginalHevcNativeMath.active())throw new AssertionError("native leaked after teardown");
  System.out.println("PASS R174: explicit native selection isolated per decoder worker, independent opt-in and teardown.");
 }
}
