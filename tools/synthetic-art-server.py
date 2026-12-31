#!/usr/bin/env python3
"""Original synthetic poster for the emulator's loopback test; no provider traffic."""
from http.server import BaseHTTPRequestHandler,ThreadingHTTPServer
import struct,zlib,threading,time
def chunk(t,b):return struct.pack('>I',len(b))+t+b+struct.pack('>I',zlib.crc32(t+b)&0xffffffff)
w,h=32,48
raw=b''.join(b'\0'+bytes([42+y,100,160])*w for y in range(h))
png=b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('>IIBBBBB',w,h,8,2,0,0,0))+chunk(b'IDAT',zlib.compress(raw))+chunk(b'IEND',b'')
class H(BaseHTTPRequestHandler):
 def do_GET(self):
  if self.server.server_port==18081 and self.path.startswith('/art/cover.jpg'):
   self.send_response(200);self.send_header('Content-Type','image/png');self.send_header('Content-Length',str(len(png)));self.end_headers();self.wfile.write(png)
  else:self.send_error(404)
 def log_message(self,fmt,*args):
  print('synthetic',self.server.server_port,fmt%args,flush=True)
for p in (18081,18082):
 server=ThreadingHTTPServer(('127.0.0.1',p),H)
 threading.Thread(target=server.serve_forever,daemon=True).start()
while True:time.sleep(1)
