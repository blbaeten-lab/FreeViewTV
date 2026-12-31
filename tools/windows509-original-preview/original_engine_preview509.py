"""Private original engine connection for the Windows app. No normal route change."""
import ctypes as C
import hashlib
import pathlib
import sys
import struct

class Track(C.Structure):
    _fields_=[('id',C.c_uint64),('type',C.c_uint64),('duration',C.c_uint64),('private_offset',C.c_uint64),
              ('private_size',C.c_uint32),('rate',C.c_uint32),('channels',C.c_uint32),('depth',C.c_uint32),('codec_size',C.c_uint32),('packet_count',C.c_uint32),('codec',C.c_uint8*384)]
class Packet(C.Structure):
    _fields_=[('offset',C.c_uint64),('pts_ns',C.c_int64),('size',C.c_uint32),('track_index',C.c_uint32),('key',C.c_uint32)]
class FlacInfo(C.Structure):
    _fields_=[('rate',C.c_uint32),('channels',C.c_uint32),('depth',C.c_uint32),('frames',C.c_uint32)]

U8=C.POINTER(C.c_uint8)
SZ=C.POINTER(C.c_size_t)
def array(data):
    return (C.c_uint8*len(data)).from_buffer_copy(data)
def require(value, reason):
    if not value: raise ValueError(reason)

def crc(data, width, poly):
    state=0
    for byte in data:
        state ^= byte << (width-8)
        for _ in range(8):
            state=((state << 1)^poly if state & (1<<(width-1)) else state<<1)&((1<<width)-1)
    return state

def element(tag, data):
    require(len(data)<16383,'fixture element bound')
    id_bytes=tag.to_bytes((tag.bit_length()+7)//8,'big')
    n=len(data)
    size=bytes([128|n]) if n<127 else bytes([64|(n>>8),n&255])
    return id_bytes+size+data

def synthetic_flac():
    # Procedural non-musical signed samples; FLAC verbatim subframe.
    samples=(-32768,-12001,-777,-1,0,1,777,12001,32767,4321,-4321,9,-9,1536,-1536,5)
    n=len(samples)
    info=struct.pack('>HH',n,n)+bytes(6)+((48000<<44)|(15<<36)|n).to_bytes(8,'big')+bytes(16)
    header=bytes([0xff,0xf8,0x6a,0x08,0,n-1])
    header+=bytes([crc(header,8,0x07)])
    frame=header+b'\x02'+struct.pack('>'+('h'*n),*samples)
    frame+=crc(frame,16,0x8005).to_bytes(2,'big')
    head=element(0x1a45dfa3,element(0x4282,b'matroska'))
    track=element(0xd7,b'\x01')+element(0x83,b'\x02')+element(0x86,b'A_FLAC')+element(0x63a2,info)
    tracks=element(0x1654ae6b,element(0xae,track))
    cluster=element(0x1f43b675,element(0xe7,b'\x00')+element(0xa3,b'\x81\x00\x00\x80'+frame))
    return head+element(0x18538067,tracks+cluster),samples

def library_name():
    if sys.platform=='win32':return 'elite_original_engine.dll'
    if sys.platform=='darwin':return 'libelite_original_engine.dylib'
    return 'libelite_original_engine.so'

class OriginalEngine:
    def __init__(self, folder):
        root=pathlib.Path(folder).resolve()
        binary=root/library_name()
        digest=(root/'engine.sha256').read_text(encoding='ascii').strip()
        require(len(digest)==64 and all(x in '0123456789abcdef' for x in digest),'native binary pin')
        require(binary.is_file() and hashlib.sha256(binary.read_bytes()).hexdigest()==digest,'native binary integrity')
        self.lib=C.CDLL(str(binary))
        self.lib.elite_mkv_index.argtypes=[U8,C.c_size_t,C.POINTER(Track),C.c_size_t,C.POINTER(Packet),C.c_size_t,SZ,SZ]
        self.lib.elite_mkv_index.restype=C.c_int
        self.lib.elite_flac_decode_frame.argtypes=[U8,C.c_size_t,U8,C.c_size_t,C.POINTER(C.c_int32),C.c_size_t,C.POINTER(FlacInfo),SZ]
        self.lib.elite_flac_decode_frame.restype=C.c_int
        self.lib.elite_audio_pcm.argtypes=[U8,C.c_size_t,C.c_uint32,C.c_uint32,C.POINTER(C.c_int16),C.c_size_t,SZ]
        self.lib.elite_audio_pcm.restype=C.c_int
        self.lib.elite_hevc_inverse_transform.argtypes=[C.POINTER(C.c_int32),C.c_size_t,C.POINTER(C.c_int32),C.c_size_t,C.c_uint32,C.c_uint32,C.c_uint32]
        self.lib.elite_hevc_inverse_transform.restype=C.c_int
    def finite_flac(self, data):
        require(isinstance(data,bytes) and 0<len(data)<=65536,'private finite fixture bound')
        tracks=(Track*4)();packets=(Packet*512)();nt=C.c_size_t();np=C.c_size_t()
        rc=self.lib.elite_mkv_index(array(data),len(data),tracks,len(tracks),packets,len(packets),C.byref(nt),C.byref(np))
        require(rc==0 and nt.value==1 and 0<np.value<=len(packets),'native Matroska index failed')
        tr=tracks[0];require(tr.type==2 and tr.codec_size==6 and bytes(tr.codec[:6])==b'A_FLAC','private FLAC track required')
        require(tr.private_offset+tr.private_size<=len(data) and tr.private_size<=1024,'private data index bounds')
        private=data[tr.private_offset:tr.private_offset+tr.private_size]
        result=[];last=None
        for p in packets[:np.value]:
            require(p.track_index==0 and p.offset+p.size<=len(data) and p.size>0,'native packet range')
            frame=data[p.offset:p.offset+p.size];out=(C.c_int32*4096)();info=FlacInfo();count=C.c_size_t()
            rc=self.lib.elite_flac_decode_frame(array(private),len(private),array(frame),len(frame),out,len(out),C.byref(info),C.byref(count))
            require(rc==0 and 0<count.value<=len(out) and count.value==info.channels*info.frames,'native FLAC frame failed')
            fmt=(info.rate,info.channels,info.depth)
            require(last is None or fmt==last,'format change');last=fmt
            result.extend(out[:count.value]);require(len(result)<=65536,'private sample bound')
        return last,tuple(result),np.value
    def exact_preview(self):
        media,expected=synthetic_flac()
        first=self.finite_flac(media);replay=self.finite_flac(media)
        require(first==replay and first==((48000,1,16),expected,1),'native first/replay mismatch')
        raw=struct.pack('>'+('h'*len(expected)),*expected);out=(C.c_int16*len(expected))();count=C.c_size_t()
        require(self.lib.elite_audio_pcm(array(raw),len(raw),16,1,out,len(out),C.byref(count))==0 and count.value==len(expected) and tuple(out)==expected,'native PCM mismatch')
        for depth in (8,10):
            coeff=(C.c_int32*16)();res=(C.c_int32*16)()
            require(self.lib.elite_hevc_inverse_transform(coeff,16,res,16,4,depth,0)==0 and not any(res),'native transform mismatch')
        return {'packets':first[2]+replay[2],'samples':2*len(expected),'pcm_samples':len(expected),'transform_samples':32,'sample_rate':48000,'channels':1,'depth':16,'digest':hashlib.sha256(raw).hexdigest()}
