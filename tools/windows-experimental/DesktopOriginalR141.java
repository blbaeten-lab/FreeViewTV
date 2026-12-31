package com.freeview.tv.proprietary;

import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.GZIPInputStream;
import javax.imageio.ImageIO;
import javax.sound.sampled.*;

/** Desktop-only validation adapter for the exact R141 original decoder.
 * Headless PNG/PCM WAV sink; no external codec, speaker, screen or production app.
 * Independent reference YUV samples are only used for comparison after sink readback.
 */
public final class DesktopOriginalR141 {
    static final int W=64,H=64,PIXELS=W*H,PLANES=6144,RATE=48000,CHANNELS=2;
    record Profile(String name,String ref,int frames,int flacSamples,int aacSamples,String sha8,String sha10) {
        String sha(int depth){return depth==8?sha8:sha10;}
    }
    static final Profile[] PROFILES={
      new Profile("moving","hevc-r112-nxn",3,57600,61440,
        "943992115f2d1a2167096c4153ae74d2f1b5acf7032acb4e58c7a41a1b57a4b5","83333bce53cc5aed9292f6225b59ea227c9d961086cb8465f2b394151a7d6a99"),
      new Profile("weighted","hevc-r119-weight3-",6,115200,118784,
        "fddb71f8832a24ca8f25d08844c36904de78bbe1d41f85196cae20bff76dacc6","aaeb460ab7a139589366fe7f04273bf664f0f9a7e72b469ca20d6f18bec09bb7"),
      new Profile("temporal","hevc-r121-temporal2-",6,115200,118784,
        "eb24b389dcf48361d0816fbe42957001720eecaa6ea1ad794b65dd7530da4438","c24b293b56434db37c5ec756be88188d14cbae5ce1172be237e2787f184699de"),
      new Profile("poc-wrap","hevc-r138-wrap-",23,441600,444416,
        "5b588f29ea43f9646db6cd07f65f4e122f65896c5a2b3ab155d972da70296926","57383a80288136e7bdab7818564454e8b56e0f6dff20200b575714bded7964d7")
    };
    static void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);}
    static String hex(byte[] bytes){return HexFormat.of().formatHex(bytes);}
    static MessageDigest sha(){try{return MessageDigest.getInstance("SHA-256");}catch(Exception e){throw new IllegalStateException(e);}}
    static int sample(byte[] raw,int at,int depth){int i=depth==8?at:at*2;return depth==8?raw[i]&255:(raw[i]&255)|((raw[i+1]&255)<<8);}
    static int clip(int value){return Math.max(0,Math.min(255,value));}
    // Reference conversion independent of the production decoder/sink: existing raw YUV fixture, integer limited-range 601 mapping.
    static int referencePixel(byte[] raw,int frame,int x,int y,int depth){
        int base=frame*PLANES,scale=depth==10?4:1, c=(y/2)*32+x/2;
        int l=sample(raw,base+y*W+x,depth)-16*scale;
        int u=sample(raw,base+4096+c,depth)-128*scale;
        int v=sample(raw,base+5120+c,depth)-128*scale;
        int r=clip(Math.floorDiv(298*l+409*v+128*scale,256*scale));
        int g=clip(Math.floorDiv(298*l-100*u-208*v+128*scale,256*scale));
        int b=clip(Math.floorDiv(298*l+516*u+128*scale,256*scale));
        return 0xff000000|(r<<16)|(g<<8)|b;
    }
    static void argb(MessageDigest d,int v){d.update((byte)(v>>>24));d.update((byte)(v>>>16));d.update((byte)(v>>>8));d.update((byte)v);}
    static final class Sink implements OriginalMediaPipeline.Sink,OriginalLivePresentation.Sink {
        final Path directory;final Profile profile;final int depth;final boolean hls;final byte[] reference;
        final MessageDigest ordered=sha(),expectedOrdered=sha();
        final ByteArrayOutputStream pcm=new ByteArrayOutputStream();
        int frames=0,pixels=0,events=0,samples=0;
        long lastVideo=-1,lastAudio=-1;
        Sink(Path path,Profile profile,int depth,boolean hls,byte[] reference)throws IOException{
            this.directory=path;this.profile=profile;this.depth=depth;this.hls=hls;this.reference=reference;
            Files.createDirectories(path);
        }
        @Override public void discontinuity(long timestamp){check(events==0&&frames==0&&samples==0,"unexpected late discontinuity");events++;}
        @Override public void video(long timestamp,OriginalMjpeg.Frame frame){
            check(timestamp>=0&&timestamp>lastVideo,"non-increasing video timestamps");lastVideo=timestamp;
            check(frame.width==W&&frame.height==H&&frame.argb.length==PIXELS&&frames<profile.frames(),"bad actual geometry/count");
            try{
                BufferedImage surface=new BufferedImage(W,H,BufferedImage.TYPE_INT_ARGB);
                surface.setRGB(0,0,W,H,frame.argb,0,W);
                int[] actual=surface.getRGB(0,0,W,H,null,0,W);
                Path png=directory.resolve(String.format(Locale.ROOT,"frame-%02d.png",frames));
                check(ImageIO.write(surface,"png",png.toFile()),"PNG writer unavailable");
                BufferedImage read=ImageIO.read(png.toFile());check(read!=null&&read.getWidth()==W&&read.getHeight()==H,"PNG readback geometry");
                int[] persisted=read.getRGB(0,0,W,H,null,0,W);
                MessageDigest frameHash=sha(),expectedHash=sha();
                for(int y=0;y<H;y++)for(int x=0;x<W;x++){
                    int at=y*W+x,expected=referencePixel(reference,frames,x,y,depth);
                    check(actual[at]==frame.argb[at]&&persisted[at]==actual[at]&&persisted[at]==expected,
                      profile.name()+" depth="+depth+" frame="+frames+" pixel="+at+" mismatch");
                    argb(frameHash,persisted[at]);argb(expectedHash,expected);pixels++;
                }
                ordered.update(frameHash.digest());expectedOrdered.update(expectedHash.digest());frames++;
            } catch(IOException e){throw new UncheckedIOException(e);}
        }
        void audioHeader(long t,int rate,int channels){
            check(t>=0&&t>=lastAudio,"audio timestamps not monotonic");lastAudio=t;
            check(rate==RATE&&channels==CHANNELS,"actual PCM metadata");
        }
        void append(int value){
            check(value>=Short.MIN_VALUE&&value<=Short.MAX_VALUE,"PCM16 bounds");
            check(samples<(hls?profile.aacSamples():profile.flacSamples()),"extra PCM sample");
            pcm.write(value&255);pcm.write((value>>>8)&255);samples++;
        }
        @Override public void audio(long t,OriginalFlac.Audio audio){
            audioHeader(t,audio.rate,audio.channels);check(audio.bits==16,"FLAC output must be 16-bit");
            for(int value:audio.samples)append(value);
        }
        @Override public void audio(long t,int rate,int channels,short[] data){
            audioHeader(t,rate,channels);for(short value:data)append(value);
        }
        String finish()throws IOException,UnsupportedAudioFileException{
            int expectedSamples=hls?profile.aacSamples():profile.flacSamples();
            check(frames==profile.frames()&&pixels==frames*PIXELS&&samples==expectedSamples,"wrong frame/pixel/audio count");
            byte[] actual=pcm.toByteArray();check(actual.length==samples*2,"PCM byte length");
            AudioFormat format=new AudioFormat(RATE,16,CHANNELS,true,false);
            Path wav=directory.resolve("decoded-pcm.wav");
            try(AudioInputStream audio=new AudioInputStream(new ByteArrayInputStream(actual),format,samples/CHANNELS)){
                check(AudioSystem.write(audio,AudioFileFormat.Type.WAVE,wav.toFile())>actual.length,"WAV write");
            }
            byte[] read;
            try(AudioInputStream audio=AudioSystem.getAudioInputStream(wav.toFile())){
                AudioFormat f=audio.getFormat();check(f.getEncoding().equals(AudioFormat.Encoding.PCM_SIGNED)&&f.getSampleRate()==RATE&&f.getSampleSizeInBits()==16&&f.getChannels()==CHANNELS&&!f.isBigEndian(),"WAV PCM metadata");
                check(audio.getFrameLength()==samples/CHANNELS,"WAV frame count");read=audio.readAllBytes();
            }
            check(Arrays.equals(actual,read),"WAV PCM readback differs");
            // These specific bundled FLAC/AAC streams encode silence. Compare independent exact expected PCM bytes.
            check(Arrays.equals(read,new byte[expectedSamples*2]),"synthetic silence samples differ");
            String order=hex(ordered.digest()), independent=hex(expectedOrdered.digest());
            check(order.equals(independent)&&order.equals(profile.sha(depth)),"exact ordered ARGB digest");
            String line=String.format(Locale.ROOT,"%s\t%d\t%s\t%d\t%d\t%d\t%s\t%s",
              profile.name(),depth,hls?"HLS-AAC":"MKV-FLAC",frames,pixels,samples,order,hex(sha().digest(read)));
            Files.writeString(directory.resolve("readback.tsv"),line+"\n");return line;
        }
    }
    public static void main(String[] args)throws Exception{
        check(args.length==2,"Usage: DesktopOriginalR141 <exact source root> <new output directory>");
        Path source=Path.of(args[0]).toAbsolutePath(),output=Path.of(args[1]).toAbsolutePath();
        check(!Files.exists(output),"output directory must be new");Files.createDirectories(output);
        Path assets=source.resolve("app/src/main/assets"),refs=source.resolve("tests/fixtures");
        StringBuilder report=new StringBuilder("profile\tdepth\ttransport\tpass\tframes\tpixels\tpcm_samples\tordered_argb_sha256\tpcm_sha256\n");
        int allFrames=0,allPixels=0,allSamples=0;
        for(Profile profile:PROFILES)for(int depth:new int[]{8,10}){
            boolean wrap=profile.name().equals("poc-wrap");
            byte[] raw;
            try(var in=new GZIPInputStream(Files.newInputStream(refs.resolve(profile.ref()+depth+".yuv.gz")))){raw=in.readAllBytes();}
            check(raw.length==PLANES*profile.frames()*(depth==10?2:1),"reference fixture length");
            try(var input=MediaInput.file(assets.resolve("original-hevc-"+profile.name()+depth+"-demo.mkv").toFile())){
                var pipe=new OriginalMediaPipeline(new MatroskaDemuxer(input),0,null,true);String previous=null;
                for(int pass=0;pass<2;pass++){long now=pass*6000000L;
                    if(pass!=0)check(pipe.seekUs(wrap?4300000:0,now)==0,"exact rewind/long-GOP seek anchor");pipe.play(now);
                    Sink sink=new Sink(output.resolve(profile.name()+depth+"-mkv-"+pass),profile,depth,false,raw);
                    int attempts=0;while(!pipe.ended()){check(++attempts<2000,"bounded MKV progress");check(pipe.pump(now+5500000L,8,sink)>0||pipe.ended(),"MKV stalled");}
                    String line=sink.finish();if(previous!=null)check(previous.equals(line),"MKV first/replay evidence differs");previous=line;
                    report.append(withPass(line,pass));allFrames+=sink.frames;allPixels+=sink.pixels;allSamples+=sink.samples;
                }
            }
            boolean multi=profile.frames()>=6,weighted=profile.name().equals("weighted"),temporal=profile.name().equals("temporal");
            // OriginalSyntheticHlsDemo verifies fixture SHA and serves its original source over 127.0.0.1; no provider URL.
            try(var demo=new OriginalSyntheticHlsDemo(Files.newInputStream(assets.resolve("original-hls-"+profile.name()+depth+".ts")),null,false,false,depth,true,multi,weighted,temporal,false,wrap,wrap)){
                var live=new OriginalLivePresentation(0,2*1024*1024,false);String previous=null;
                for(int pass=0;pass<2;pass++){long now=pass*6000000L;if(pass!=0)live.reset(now);
                    var batch=demo.decode(now);check(batch.size()==1&&live.offer(batch.get(0),now),"loopback HLS admission");
                    live.finish(now);live.play(now);
                    Sink sink=new Sink(output.resolve(profile.name()+depth+"-hls-"+pass),profile,depth,true,raw);
                    int attempts=0;while(live.queuedEvents()>0){check(++attempts<2000,"bounded HLS progress");check(live.pump(now+6000000L,8,sink)>0,"HLS stalled");}
                    check(live.ended(now+6000000L),"HLS incomplete");
                    String line=sink.finish();if(previous!=null)check(previous.equals(line),"HLS first/replay evidence differs");previous=line;
                    report.append(withPass(line,pass));allFrames+=sink.frames;allPixels+=sink.pixels;allSamples+=sink.samples;
                }
            }
        }
        check(allFrames==304&&allPixels==1245184&&allSamples==5892096,"overall independent counts");
        Files.writeString(output.resolve("desktop-parity.tsv"),report);
        System.out.printf(Locale.ROOT,"PASS R141 desktop headless: %d PNG frame readbacks / %d independent ARGB pixels / %d exact silent WAV PCM16 samples; 32 passes with ordered digests, original MKV and pinned loopback HLS. No physical display/audio device tested.%n",allFrames,allPixels,allSamples);
    }
    static String withPass(String line,int pass){String[] cols=line.split("\t",4);return cols[0]+"\t"+cols[1]+"\t"+cols[2]+"\t"+(pass==0?"first":"replay")+"\t"+cols[3]+"\n";}
}
