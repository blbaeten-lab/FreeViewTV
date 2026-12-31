"""Artifact-only probe of a pinned Windows source-built FFmpeg. Not app parity or legal clearance."""
import functools
import hashlib
import http.server
import json
import re
import subprocess
import sys
import struct
import threading
from pathlib import Path

def assert_license_config(buildconf, license_text):
    for flag in ("--enable-gpl", "--enable-nonfree", "--enable-version3", "--enable-libx264", "--enable-libx265"):
        if re.search(r"(?<!\S)" + re.escape(flag) + r"(?!\S)", buildconf):
            raise ValueError("Prohibited configure flag: " + flag)
    for flag in ("--disable-gpl", "--disable-nonfree", "--disable-version3", "--disable-autodetect", "--enable-schannel", "--enable-mediafoundation", "--enable-libkvazaar"):
        if flag not in buildconf:
            raise ValueError("Missing pinned configure flag: " + flag)
    license_text = re.sub(r"\s+", " ", license_text)
    if "GNU Lesser General Public License" not in license_text or "version 2.1 of the License" not in license_text:
        raise ValueError("Missing positive LGPL version 2.1 license output")
    if re.search(r"under the terms of the GNU General Public License", license_text):
        raise ValueError("GPL license output")

class Probe:
    def __init__(self, ffmpeg, ffprobe, kvz8, kvz10, out):
        self.ffmpeg = str(Path(ffmpeg).resolve())
        self.ffprobe = str(Path(ffprobe).resolve())
        self.kvz={8:str(Path(kvz8).resolve()),10:str(Path(kvz10).resolve())}
        self.out = Path(out).resolve()
        self.out.mkdir(parents=True, exist_ok=False)
        self.results = {}
    def run(self, label, exe, args, *, required=True):
        cmd = [exe, *map(str,args)]
        proc = subprocess.run(cmd, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=60, check=False)
        txt = proc.stdout.decode("utf-8", "replace")
        (self.out/(label+".txt")).write_text(repr(cmd)+"\nexit="+str(proc.returncode)+"\n"+txt,encoding="utf-8")
        if required and proc.returncode:
            raise RuntimeError(label+": native command failed")
        return proc.returncode, txt
    def ff(self,label,args,**kw):
        return self.run(label,self.ffmpeg,args,**kw)
    def probe(self,label,file):
        _,txt=self.run(label,self.ffprobe,["-v","error","-show_streams","-show_format","-of","json",file])
        return json.loads(txt)
    def decode(self,label,file):
        self.ff(label,["-v","error","-xerror","-i",file,"-map","0:v:0","-map","0:a:0","-f","null","-"])
    def hls(self):
        playlist=self.out/"record-fixture.m3u8"
        self.ff("synthetic-hls-input",["-v","error","-f","lavfi","-i","testsrc2=size=320x240:rate=24","-f","lavfi","-i","sine=frequency=1000:sample_rate=48000","-t","2","-c:v","mpeg2video","-q:v","2","-g","12","-c:a","aac","-f","hls","-hls_time","1","-hls_list_size","0","-hls_segment_filename",self.out/"record-%d.ts","-y",playlist])
        server=http.server.ThreadingHTTPServer(("127.0.0.1",0),functools.partial(http.server.SimpleHTTPRequestHandler,directory=str(self.out)))
        worker=threading.Thread(target=server.serve_forever,daemon=True)
        worker.start()
        try:
            ts=self.out/"recorded.ts"
            url="http://127.0.0.1:%d/%s"%(server.server_port,playlist.name)
            self.ff("record-hls-exact-remux-pattern",["-hide_banner","-loglevel","error","-rw_timeout","5000000","-protocol_whitelist","http,https,tcp,tls","-f","hls","-i",url,"-map","0:v:0","-map","0:a:0?","-c","copy","-t","2","-f","mpegts","-y",ts])
            bytes_=ts.read_bytes()
            if len(bytes_)<564 or any(bytes_[i]!=0x47 for i in (0,188,376)):
                raise RuntimeError("Invalid MPEG-TS sync")
            streams=self.probe("recorded-ts-probe",ts)["streams"]
            if [(s["codec_type"],s["codec_name"]) for s in streams] != [("video","mpeg2video"),("audio","aac")]:
                raise RuntimeError("HLS recording stream types changed")
            self.decode("recorded-ts-full-decode",ts)
        finally:
            server.shutdown();server.server_close();worker.join(5)
        self.results["hls_record_copy"]="PASS synthetic unencrypted loopback HTTP (MPEG2/AAC); HTTPS is listed, not a handshake test"
    def tutorial(self):
        for hw in (0,1):
            output=self.out/f"tutorial-h264-mf-{hw}.mp4"
            code,_=self.ff(f"tutorial-encode-mode-{hw}",["-v","error","-f","lavfi","-i","testsrc2=size=640x360:rate=24","-f","lavfi","-i","sine=frequency=1000:sample_rate=48000","-t","2","-c:v","h264_mf","-hw_encoding",str(hw),"-b:v","600k","-pix_fmt","yuv420p","-c:a","aac","-ar","48000","-ac","1","-shortest","-y",output],required=False)
            if code==0:
                data=self.probe(f"tutorial-probe-{hw}",output)["streams"]
                if [(s["codec_type"],s["codec_name"]) for s in data] != [("video","h264"),("audio","aac")]:
                    continue
                self.decode(f"tutorial-full-decode-{hw}",output)
                listing=self.out/"tutorial-concat.txt"
                listing.write_text(f"file '{output.name}'\nfile '{output.name}'\n",encoding="utf-8")
                concat=self.out/"tutorial-concat.mp4"
                self.ff("tutorial-concat-remux",["-v","error","-f","concat","-safe","0","-i",listing,"-c","copy","-movflags","+faststart","-y",concat])
                self.decode("tutorial-concat-full-decode",concat)
                self.results["tutorial_h264"]="PASS synthetic H264/AAC via h264_mf hw_encoding="+str(hw)+"; no libx264 CRF/preset or actual generated lessons tested"
                return
        self.results["tutorial_h264"]="FAIL no usable Media Foundation H264 encoder on this host"
        raise RuntimeError(self.results["tutorial_h264"])
    def archive(self):
        subs=self.out/"synthetic.srt";subs.write_text("1\n00:00:00,000 --> 00:00:01,800\nTest pattern\n",encoding="utf-8")
        attachment=self.out/"attachment.txt";attachment.write_text("Synthetic attachment",encoding="utf-8")
        source=self.out/"archive-source.mkv"
        self.ff("archive-fixture",["-v","error","-f","lavfi","-i","testsrc2=size=640x360:rate=24","-f","lavfi","-i","sine=frequency=1000:sample_rate=48000","-i",subs,"-map","0:v","-map","1:a","-map","2:s","-t","2","-c:v","mpeg4","-q:v","1","-c:a","aac","-ac","2","-c:s","srt","-attach",attachment,"-metadata:s:t","mimetype=text/plain","-metadata","title=synthetic test archive","-y",source])
        old=self.probe("archive-source-probe",source)
        # 8-bit exact wrapper preflight: never silently reduce depth or scale dimensions.
        original={s["codec_type"]:s for s in old["streams"]}
        video=original["video"]
        if video["pix_fmt"]!="yuv420p" or video["width"]%8 or video["height"]%8:
            raise RuntimeError("Source unsupported by stock 8-bit Kvazaar wrapper")
        sizes={}
        for qp in (22,26,30):
            dest=self.out/f"archive-hevc-kvazaar-qp{qp}.mkv"
            code,log=self.ff(f"archive-hevc-kvazaar-qp{qp}",["-nostdin","-v","warning","-i",source,"-map","0:v","-map","0:a?","-map","0:s?","-map","0:t?","-map_metadata","0","-map_chapters","0","-c","copy","-c:v","libkvazaar","-pix_fmt","+yuv420p","-kvazaar-params",f"preset=fast,qp={qp},threads=2","-y",dest],required=False)
            if code or "Invalid option:" in log: raise RuntimeError("Kvazaar encode/parameter rejection")
            new=self.probe(f"archive-target-probe-qp{qp}",dest)
            final={s["codec_type"]:s for s in new["streams"]}
            if original.keys()!=final.keys() or final["video"]["codec_name"]!="hevc" or final["video"]["pix_fmt"]!="yuv420p":raise RuntimeError("Archive stream set/depth differs")
            if (final["video"]["width"],final["video"]["height"])!=(video["width"],video["height"]):raise RuntimeError("Archive dimensions changed")
            if any(final[t].get("codec_name")!=original[t].get("codec_name") for t in ("audio","subtitle","attachment")):raise RuntimeError("Original copied codecs differ")
            if final["attachment"].get("tags",{}).get("mimetype")!=original["attachment"].get("tags",{}).get("mimetype"):raise RuntimeError("Attachment metadata changed")
            if final["attachment"].get("extradata_size")!=original["attachment"].get("extradata_size"):raise RuntimeError("Attachment size changed")
            if final["audio"]["sample_rate"]!=original["audio"]["sample_rate"] or final["audio"]["channels"]!=original["audio"]["channels"]:raise RuntimeError("Audio format changed")
            if new["format"].get("tags",{}).get("title")!="synthetic test archive":raise RuntimeError("Title lost")
            if not (0<dest.stat().st_size<source.stat().st_size):raise RuntimeError("Synthetic archive not smaller")
            self.decode(f"archive-kvazaar-full-decode-qp{qp}",dest)
            sizes[str(qp)]=dest.stat().st_size
        self.results["archive_hevc"]="PASS three explicit 8-bit software Kvazaar QP outputs smaller; video/audio/subtitle/attachment/title retained; QP is not x265 CRF"
        self.results["archive_size_bytes"]={"original":source.stat().st_size,**sizes}
    def depth_cli(self):
        # Two independently compiled CLI variants. No implicit 8->10 expansion:
        # synthetic source contains actual values at each bit depth.
        pinned={8:"cd23cea6dd69ac788d5fd10363e0f471acb8dc6b1b572c4f0d8c0d3743edb491",10:"8a6d2c8e0357c478046e663fb26ea2277e7d7f249e0480b86a3ea01d0aea052a"}
        depth_results={}
        for depth in (8,10):
            raw=bytearray()
            for frame in range(6):
                for plane,(w,h) in enumerate(((64,64),(32,32),(32,32))):
                    for y in range(h):
                        for x in range(w):
                            v=(x*17+y*13+frame*23+plane*65)%((1<<depth)-32)+16
                            raw.extend(bytes([v]) if depth==8 else struct.pack("<H",v))
            source=self.out/f"independent-raw-{depth}.yuv";source.write_bytes(raw)
            if hashlib.sha256(raw).hexdigest()!=pinned[depth]:raise RuntimeError("Independent fixture hash drift")
            output=self.out/f"kvazaar-lossless-{depth}.hevc"
            self.run(f"kvazaar-cli-version-{depth}",self.kvz[depth],["--version"])
            self.run(f"kvazaar-cli-lossless-{depth}",self.kvz[depth],["-i",source,"--input-res","64x64","--input-fps","24","--input-bitdepth",str(depth),"--frames","6","--preset","ultrafast","--lossless","--threads","2","-o",output])
            pix="yuv420p" if depth==8 else "yuv420p10le"
            profile="Main" if depth==8 else "Main 10"
            _,text=self.run(f"kvazaar-cli-probe-{depth}",self.ffprobe,["-v","error","-count_frames","-show_streams","-of","json",output])
            stream=json.loads(text)["streams"][0]
            if (stream["codec_name"],stream["profile"],stream["pix_fmt"],stream["width"],stream["height"],stream["nb_read_frames"])!=("hevc",profile,pix,64,64,"6"):
                raise RuntimeError("HEVC profile/depth/frame-count mismatch")
            read=self.out/f"kvazaar-lossless-readback-{depth}.yuv"
            self.ff(f"kvazaar-cli-decode-{depth}",["-v","error","-xerror","-i",output,"-pix_fmt","+"+pix,"-f","rawvideo","-y",read])
            if read.read_bytes()!=raw:raise RuntimeError("Lossless decode differs from exact independent input")
            depth_results[str(depth)]={"profile":profile,"pix_fmt":pix,"frames":6,"source_readback_sha256":pinned[depth],"exact_samples":6*64*64*3//2}
        self.results["separate_depth_cli"]=depth_results
        self.results["main10_scope"]="PASS independent true 10-bit lossless raw CFR proof via separately compiled Kvazaar CLI, not stock FFmpeg wrapper or arbitrary timestamp/HDR archive integration"
    def execute(self):
        errors=[]
        try:
            _,conf=self.ff("buildconf",["-buildconf"])
            _,license_=self.ff("license",["-L"])
            assert_license_config(conf,license_)
            _,enc=self.ff("encoders",["-encoders"])
            _,protos=self.ff("protocols",["-protocols"])
            for needed in ("h264_mf","libkvazaar","aac","mpeg4","mpeg2video"):
                if not re.search(r"(?m)^\s*[A-Z.]+\s+"+re.escape(needed)+r"\s",enc):
                    raise RuntimeError("Required encoder not compiled: "+needed)
            for needed in ("http","https","tcp","tls"):
                if not re.search(r"(?m)^\s*"+needed+r"\s*$",protos):
                    raise RuntimeError("Required input/output protocol absent: "+needed)
            self.results["build_license_config"]="PASS explicit no-GPL/nonfree/version3 config and positive LGPL output (not legal clearance)"
        except Exception as e:
            errors.append(str(e))
        if not errors:
            for test in (self.hls,self.tutorial,self.archive,self.depth_cli):
                try:test()
                except Exception as e:errors.append(f"{test.__name__}: {e}")
        self.results.update({"errors":errors,"passed":not errors,"scope":"Windows host synthetic probe; no stable application, actual provider, Main10/HDR, physical playback or legal clearance"})
        (self.out/"capability-result.json").write_text(json.dumps(self.results,indent=2)+"\n",encoding="utf-8")
        print(json.dumps(self.results,indent=2))
        return not errors

if __name__=="__main__":
    raise SystemExit(0 if Probe(*sys.argv[1:]).execute() else 1)
