"""Opt-in recording of authorized, unencrypted HTTP HLS into a local archive."""
import os, shutil, subprocess, tempfile, time
from pathlib import Path
from urllib.parse import urlsplit
from media_encoder import encoder_path
from smart_archive import save_archive

def record_hls(url,destination,end,stop,*,max_bytes=0,reserve_bytes=64*1024*1024,progress=None):
    if urlsplit(url).scheme not in ('http','https'):raise ValueError('HTTP(S) required')
    dest=Path(destination)
    if dest.exists() or dest.is_symlink():raise FileExistsError(dest)
    duration=end-time.time()
    if stop.is_set():return 'Stopped'
    if duration<=0:return 'Missed'
    if shutil.disk_usage(dest.parent).free<reserve_bytes+188*6:return 'Storage limit'
    with tempfile.TemporaryDirectory(prefix='.elite-hls-',dir=dest.parent) as directory:
        video=Path(directory)/'capture.ts';candidate=Path(directory)/'capture.elite'
        cmd=[encoder_path(),'-hide_banner','-loglevel','error','-rw_timeout','5000000','-protocol_whitelist','http,https,tcp,tls','-f','hls','-i',url,'-map','0:v:0','-map','0:a:0?','-c','copy','-t',str(duration),'-f','mpegts']
        if max_bytes:cmd+=['-fs',str(max_bytes)]
        cmd+=['-y',str(video)]
        status=None
        with open(Path(directory)/'capture.log','wb') as log:
            p=subprocess.Popen(cmd,stdin=subprocess.PIPE,stdout=subprocess.DEVNULL,stderr=log,creationflags=getattr(subprocess,'CREATE_NO_WINDOW',0))
            try:
                while p.poll() is None:
                    size=video.stat().st_size if video.exists() else 0
                    if progress:progress(size)
                    if shutil.disk_usage(dest.parent).free < reserve_bytes+size:status='Storage limit';break
                    if max_bytes and size>=max_bytes:status='Storage limit';break
                    if stop.is_set():status='Stopped';break
                    if time.time()>=end:status='Completed';break
                    time.sleep(.2)
            finally:
                if p.poll() is None:
                    try:p.stdin.write(b'q\n');p.stdin.flush();p.wait(timeout=6)
                    except (OSError,subprocess.TimeoutExpired):
                        p.kill();p.wait()
                p.stdin.close()
        if not video.exists() or video.stat().st_size<188*3:
            if status in ('Stopped','Storage limit'):return status
            raise RuntimeError('No usable HLS recording')
        with video.open('rb') as f:
            sample=f.read(188*3)
        if any(sample[i]!=0x47 for i in range(0,188*3,188)):raise ValueError('Invalid MPEG-TS recording')
        save_archive(video,candidate,reserve_bytes=reserve_bytes)
        if os.name=='nt':os.rename(candidate,dest)
        else:os.link(candidate,dest)
        return status or ('Storage limit' if max_bytes and video.stat().st_size>=max_bytes else 'Completed' if time.time()>=end-1 and p.returncode==0 else 'Partial')
