"""Artifact-only probe of a pinned Windows source-built FFmpeg. Not app parity or legal clearance."""
import functools
import hashlib
import http.server
import json
import re
import subprocess
import sys
import threading
from pathlib import Path

def assert_license_config(buildconf, license_text):
    for flag in ("--enable-gpl", "--enable-nonfree", "--enable-version3", "--enable-libx264", "--enable-libx265"):
        if re.search(r"(?<!\S)" + re.escape(flag) + r"(?!\S)", buildconf):
            raise ValueError("Prohibited configure flag: " + flag)
    for flag in ("--disable-gpl", "--disable-nonfree", "--disable-version3", "--disable-autodetect", "--enable-schannel", "--enable-mediafoundation"):
        if flag not in buildconf:
            raise ValueError("Missing pinned configure flag: " + flag)
    license_text = re.sub(r"\s+", " ", license_text)
    if "GNU Lesser General Public License" not in license_text or "version 2.1 of the License" not in license_text:
        raise ValueError("Missing positive LGPL version 2.1 license output")
    if re.search(r"under the terms of the GNU General Public License", license_text):
        raise ValueError("GPL license output")

class Probe:
    def __init__(self, ffmpeg, ffprobe, out):
        self.ffmpeg = str(Path(ffmpeg).resolve())
        self.ffprobe = str(Path(ffprobe).resolve())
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
        for hw in (0,1):
            dest=self.out/f"archive-hevc-mf-{hw}.mkv"
            code,_=self.ff(f"archive-hevc-encode-mode-{hw}",["-nostdin","-v","error","-i",source,"-map","0:v","-map","0:a?","-map","0:s?","-map","0:t?","-map_metadata","0","-map_chapters","0","-c","copy","-c:v","hevc_mf","-hw_encoding",str(hw),"-b:v","250k","-y",dest],required=False)
            if code!=0: continue
            new=self.probe(f"archive-target-probe-{hw}",dest)
            def streams(probe):
                return {s["codec_type"]:s for s in probe["streams"]}
            original,final=streams(old),streams(new)
            if original.keys()!=final.keys() or final["video"]["codec_name"]!="hevc":continue
            if (final["video"]["width"],final["video"]["height"])!=(original["video"]["width"],original["video"]["height"]):continue
            if any(final[t].get("codec_name")!=original[t].get("codec_name") for t in ("audio","subtitle","attachment")):continue
            if final["attachment"].get("tags",{}).get("mimetype")!=original["attachment"].get("tags",{}).get("mimetype"):continue
            if final["attachment"].get("extradata_size")!=original["attachment"].get("extradata_size"):continue
            if final["audio"]["sample_rate"]!=original["audio"]["sample_rate"] or final["audio"]["channels"]!=original["audio"]["channels"]:continue
            if new["format"].get("tags",{}).get("title")!="synthetic test archive":continue
            if not (0<dest.stat().st_size<source.stat().st_size):continue
            self.decode(f"archive-hevc-full-decode-{hw}",dest)
            self.results["archive_hevc"]="PASS synthetic smaller HEVC MKV, audio/subtitle/attachment mapped, title metadata; hw_encoding="+str(hw)+"; not CRF/quality/HDR/Main10 parity"
            self.results["archive_size_bytes"]=[source.stat().st_size,dest.stat().st_size]
            return
        self.results["archive_hevc"]="FAIL no smaller valid HEVC transform output with preserved synthetic streams on this host"
        raise RuntimeError(self.results["archive_hevc"])
    def execute(self):
        errors=[]
        try:
            _,conf=self.ff("buildconf",["-buildconf"])
            _,license_=self.ff("license",["-L"])
            assert_license_config(conf,license_)
            _,enc=self.ff("encoders",["-encoders"])
            _,protos=self.ff("protocols",["-protocols"])
            for needed in ("h264_mf","hevc_mf","aac","mpeg4","mpeg2video"):
                if not re.search(r"(?m)^\s*[A-Z.]+\s+"+re.escape(needed)+r"\s",enc):
                    raise RuntimeError("Required encoder not compiled: "+needed)
            for needed in ("http","https","tcp","tls"):
                if not re.search(r"(?m)^\s*"+needed+r"\s*$",protos):
                    raise RuntimeError("Required input/output protocol absent: "+needed)
            self.results["build_license_config"]="PASS explicit no-GPL/nonfree/version3 config and positive LGPL output (not legal clearance)"
        except Exception as e:
            errors.append(str(e))
        if not errors:
            for test in (self.hls,self.tutorial,self.archive):
                try:test()
                except Exception as e:errors.append(f"{test.__name__}: {e}")
        self.results.update({"errors":errors,"passed":not errors,"scope":"Windows host synthetic probe; no stable application, actual provider, Main10/HDR, physical playback or legal clearance"})
        (self.out/"capability-result.json").write_text(json.dumps(self.results,indent=2)+"\n",encoding="utf-8")
        print(json.dumps(self.results,indent=2))
        return not errors

if __name__=="__main__":
    raise SystemExit(0 if Probe(*sys.argv[1:]).execute() else 1)
