"""Artifact-only exact Main10 software HEVC wrapper gates. No third-party media."""
import hashlib,json,math,os,struct,subprocess,sys,wave
from pathlib import Path
from decimal import Decimal
F,P,E=Path(sys.argv[1]).resolve(),Path(sys.argv[2]).resolve(),Path(sys.argv[3]).resolve()
E.mkdir(parents=True,exist_ok=True)
W,H,N=160,96,40
FMT='yuv420p10le'

def run(name,args,expect_fail=False):
    command=[str(a) for a in args]
    r=subprocess.run(command,capture_output=True,timeout=180)
    (E/(name+'.log')).write_text(json.dumps(command)+'\n'+r.stdout.decode(errors='replace')+'\n'+r.stderr.decode(errors='replace'),encoding='utf-8')
    if expect_fail:
        assert r.returncode!=0, (name,'unsafe acceptance')
    else:
        assert r.returncode==0,(name,r.returncode,r.stderr.decode(errors='replace')[-2000:])
    return r.stdout

def ff(name,*args,expect_fail=False):
    return run(name,[F,'-hide_banner','-loglevel','error','-nostdin','-y',*args],expect_fail)

def probe(name,path,*args):
    out=run(name,[P,'-v','error',*args,'-of','json',path]);return json.loads(out)

def sha(p):return hashlib.sha256(Path(p).read_bytes()).hexdigest()

def video(d):return next(s for s in d['streams'] if s['codec_type']=='video')

def frame_pts(name,path):
    frames=probe(name,path,'-select_streams','v:0','-show_frames','-show_entries','frame=best_effort_timestamp_time,pix_fmt')['frames']
    assert all(x['pix_fmt']==FMT for x in frames),frames
    return [Decimal(x['best_effort_timestamp_time']) for x in frames]

def packets(name,path,selector):
    return [(Decimal(x['pts_time']),Decimal(x['duration_time']) if 'duration_time' in x else None,x['data_hash']) for x in probe(name,path,'-select_streams',selector,'-show_packets','-show_data_hash','sha256')['packets']]

def raw_fixture(depth):
    out=E/f'independent-{depth}-bit.yuv';buf=bytearray()
    for frame in range(N):
        for plane,(w,h) in enumerate(((W,H),(W//2,H//2),(W//2,H//2))):
            for y in range(h):
                for x in range(w):
                    v=((x*3+y*5+frame*19+plane*71+(55 if (x+frame*2)%47<19 and y%37<16 else 0)+((x*73 ^ y*157 ^ frame*269 ^ plane*19)&63))&255)
                    value=(v*4+((x+y+frame+plane)&3)) if depth==10 else v
                    buf.extend(struct.pack('<H',value) if depth==10 else bytes((value,)))
    out.write_bytes(buf);return out

def mkv_source(raw,stem,fmt,transfer,primaries,matrix,range_,vfr=False):
    out=E/(stem+'.mkv')
    args=['-f','rawvideo','-pixel_format',fmt,'-video_size',f'{W}x{H}','-framerate','25','-color_trc',transfer,'-color_primaries',primaries,'-colorspace',matrix,'-color_range',range_,'-i',raw,'-i',audio,'-i',subtitle,'-map','0:v','-map','1:a','-map','2:s']
    if vfr:args+=['-vf','setpts=N+floor(N/5)','-fps_mode','passthrough']
    ff(stem+'-make',*args,'-c:v','ffv1','-pix_fmt','+'+fmt,'-c:a','pcm_s16le','-c:s','copy','-color_trc',transfer,'-color_primaries',primaries,'-colorspace',matrix,'-color_range',range_,'-attach',attachment,'-metadata:s:t','mimetype=text/plain','-metadata:s:a:0','language=eng','-metadata:s:s:0','language=fra','-metadata','title=synthetic archive',out)
    return out

def gate_source(meta):
    v=video(meta)
    assert v['pix_fmt']==FMT,'not 10-bit planar input'
    unsupported=('mastering','content light','dolby','dovi','dynamic hdr','hdr10+','ambient viewing')
    for side in v.get('side_data_list',[]):
        assert not any(t in side.get('side_data_type','').lower() for t in unsupported),'unsupported HDR static/dynamic side data'
    assert v['color_transfer'] in ('bt709','smpte2084','arib-std-b67')
    assert v['color_primaries'] in ('bt709','bt2020')
    assert v['color_space'] in ('bt709','bt2020nc')
    assert v['color_range'] in ('tv','pc')

def encode(stem,source,params,expect_fail=False):
    out=E/(stem+'.mkv')
    ff(stem,'-i',source,'-map','0','-c','copy','-c:v','libkvazaar10','-pix_fmt','+'+FMT,'-fps_mode','passthrough','-enc_time_base','demux','-kvazaar-params',params,out,expect_fail=expect_fail)
    return out

def validate(stem,source,target,srcmeta,expect_pts):
    destmeta=probe(stem+'-target-streams',target,'-show_streams','-show_format','-show_data_hash','sha256')
    sv=video(srcmeta);tv=video(destmeta)
    assert [s['codec_type'] for s in srcmeta['streams']]==[s['codec_type'] for s in destmeta['streams']]
    assert srcmeta['format']['tags']['title']==destmeta['format']['tags']['title']
    assert Decimal(srcmeta['format']['duration'])==Decimal(destmeta['format']['duration'])
    assert tv['codec_name']=='hevc' and tv['pix_fmt']==FMT and tv['profile']=='Main 10',tv
    for key in ('width','height','color_range','color_transfer','color_primaries','color_space'):
        assert tv[key]==sv[key],(key,sv[key],tv[key])
    assert frame_pts(stem+'-output-frames',target)==expect_pts,(stem,'timestamp mismatch')
    # Verify the actual elementary SPS/VUI, not just Matroska container labels.
    if stem.endswith('-lossless'):
        elementary=E/(stem+'-elementary.hevc')
        ff(stem+'-extract-bitstream','-i',target,'-map','0:v:0','-c','copy','-bsf:v','hevc_mp4toannexb','-f','hevc',elementary)
        raw_video=video(probe(stem+'-elementary-signal',elementary,'-show_streams'))
        for key in ('profile','pix_fmt','color_range','color_transfer','color_primaries','color_space'):
            assert raw_video[key]==tv[key],(stem,'SPS VUI mismatch',key,raw_video[key],tv[key])
    # Compare copied packet payload and timeline, plus attachment extradata, not just stream names.
    for selector in ('a:0','s:0'):
        assert packets(stem+'-source-'+selector.replace(':',''),source,selector)==packets(stem+'-target-'+selector.replace(':',''),target,selector)
    for kind in ('audio','subtitle','attachment'):
        a=next(s for s in srcmeta['streams'] if s['codec_type']==kind)
        b=next(s for s in destmeta['streams'] if s['codec_type']==kind)
        assert a.get('codec_name')==b.get('codec_name')
        tags=lambda x:{k.lower():v for k,v in x.get('tags',{}).items()}
        for k in ('filename','mimetype','language','title'):
            assert tags(a).get(k)==tags(b).get(k)
        if kind=='attachment':assert a['extradata_hash']==b['extradata_hash']
    ff(stem+'-full-decode','-xerror','-i',target,'-map','0:v:0','-map','0:a:0','-f','null','-')
    return {'size':target.stat().st_size,'sha256':sha(target),'frames':len(expect_pts),'video_signal':{k:tv[k] for k in ('pix_fmt','profile','color_range','color_transfer','color_primaries','color_space')}}

# LGPL/no-GPL build and distinct 10-bit encoder gate.
build=run('buildconf',[F,'-buildconf']).decode(errors='replace')
# Build config is traditionally printed on stderr; use the logged combined output.
build=(E/'buildconf.log').read_text()
assert '--disable-gpl' in build and '--disable-nonfree' in build and '--disable-version3' in build
assert '--enable-gpl' not in build and '--enable-nonfree' not in build
enc=run('encoder-format',[F,'-hide_banner','-h','encoder=libkvazaar10']).decode(errors='replace')
assert 'Supported pixel formats: yuv420p10le' in enc,enc
assert [x.strip() for x in enc.splitlines() if 'Supported pixel formats:' in x]==['Supported pixel formats: yuv420p10le'],enc
raw10=raw_fixture(10);raw8=raw_fixture(8)
audio=E/'synthetic.wav'
with wave.open(str(audio),'wb') as w:
    w.setnchannels(2);w.setsampwidth(2);w.setframerate(48000)
    w.writeframes(b''.join(struct.pack('<hh',((i*67)%16384)-8192,((i*73)%16384)-8192) for i in range(120000)))
subtitle=E/'synthetic.srt';subtitle.write_text('1\n00:00:00,120 --> 00:00:00,740\nSynthetic private fixture\n\n2\n00:00:01,040 --> 00:00:01,360\nSecond subtitle\n',encoding='utf-8')
attachment=E/'synthetic.txt';attachment.write_text('Synthetic attachment; no user media.\n')
results={}
for name,trc,prim,matrix,rg,vfr in [('sdr','bt709','bt709','bt709','pc',False),('pq','smpte2084','bt2020','bt2020nc','tv',False),('hlg-vfr','arib-std-b67','bt2020','bt2020nc','tv',True)]:
    src=mkv_source(raw10,name,FMT,trc,prim,matrix,rg,vfr)
    meta=probe(name+'-source-streams',src,'-show_streams','-show_format','-show_data_hash','sha256')
    gate_source(meta);pts=frame_pts(name+'-source-frames',src)
    assert len(pts)==N and len(set(pts))==N
    assert (len(set(b-a for a,b in zip(pts,pts[1:])))>1)==vfr
    # No frame rate conversion on the raw comparison.
    loss=encode(name+'-lossless',src,'preset=fast,threads=2,lossless=1,gop=0')
    result=validate(name+'-lossless',src,loss,meta,pts)
    decoded=E/(name+'-lossless-readback.yuv')
    ff(name+'-lossless-raw','-xerror','-i',loss,'-map','0:v:0','-c:v','rawvideo','-pix_fmt','+'+FMT,'-fps_mode','passthrough','-f','rawvideo',decoded)
    assert decoded.read_bytes()==raw10.read_bytes(),(name,'low-bit/sample mismatch',sha(decoded),sha(raw10))
    result['exact_sample_count']=len(raw10.read_bytes())//2
    result['raw_sha256']=sha(raw10)
    results[name]={'lossless':result,'qp':{}}
    for qp in (22,26,30):
        target=encode(f'{name}-qp{qp}',src,f'preset=fast,qp={qp},threads=2,gop=0')
        results[name]['qp'][str(qp)]=validate(f'{name}-qp{qp}',src,target,meta,pts)
    sizes=[results[name]['qp'][str(qp)]['size'] for qp in (22,26,30)]
    assert sizes[0]>sizes[1]>sizes[2] and sizes[0]<src.stat().st_size,(name,sizes,src.stat().st_size)
    print(name, 'exact samples',result['exact_sample_count'],'QP sizes',sizes,flush=True)
src8=mkv_source(raw8,'sdr8','yuv420p','bt709','bt709','bt709','tv')
# Strict pixel-format flag rejects incompatible original 8-bit data; no promotion/downconversion.
encode('reject-8bit',src8,'preset=fast,threads=2',expect_fail=True)
src8hdr=mkv_source(raw8,'pq8','yuv420p','smpte2084','bt2020','bt2020nc','tv')
encode('reject-8bit-hdr',src8hdr,'preset=fast,threads=2',expect_fail=True)
encode('reject-unsafe-depth',E/'sdr.mkv','input-bitdepth=8',expect_fail=True)
# Actual synthetic HEVC with mastering display and MaxCLL/MaxFALL SEI.
# It is a checked-in independent fixture (generated from sample math, not any movie).
hdr=Path(__file__).with_name('static-hdr-synthetic.mkv')
assert sha(hdr)=='27719d1b7f1cb3e70d11ed79bd91f70fe6855e3c7921782599556418f5d838df'
hdr_frames=probe('actual-static-hdr-source-frames',hdr,'-select_streams','v:0','-show_frames')['frames']
side_types={s['side_data_type'] for f in hdr_frames for s in f.get('side_data_list',[])}
assert 'Mastering display metadata' in side_types and 'Content light level metadata' in side_types
encode('reject-actual-static-hdr',hdr,'preset=fast,threads=2',expect_fail=True)
assert 'Unsupported HDR' in (E/'reject-actual-static-hdr.log').read_text(), 'Actual static HDR guard not reached'
assert sha(hdr)=='27719d1b7f1cb3e70d11ed79bd91f70fe6855e3c7921782599556418f5d838df'
# Explicit application-level metadata preflight rejects unsupported static/dynamic side data.
meta=probe('static-policy-fixture',E/'pq.mkv','-show_streams')
for side in ('Mastering display metadata','Content light level metadata','DOVI configuration record','HDR10+ Dynamic Metadata','Ambient Viewing Environment'):
    video(meta)['side_data_list']=[{'side_data_type':side}]
    try:gate_source(meta)
    except AssertionError:pass
    else:raise AssertionError('Missing unsupported HDR gate: '+side)
(E/'result.json').write_text(json.dumps(results,indent=2))
print('PASS scoped Main10 SDR/PQ/HLG VFR software wrapper; unsupported HDR SEI remains blocked; no app integration.',flush=True)
