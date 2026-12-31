"""Persistent DVR schedules and guide-based series rules for authorized streams."""
import shutil, http.client, math, urllib.error, socket
from bisect import bisect_left
from datetime import datetime, timedelta
import os, sqlite3, time, threading, urllib.request, zipfile, tempfile
from pathlib import Path
from urllib.parse import urlsplit
from contextlib import closing
from smart_archive import CHUNK

class Schedule:
    def __init__(self,path):
        self.path=path
        with closing(sqlite3.connect(path)) as db, db:
            db.execute('CREATE TABLE IF NOT EXISTS jobs(id INTEGER PRIMARY KEY, title TEXT, url TEXT, start REAL, end REAL, destination TEXT UNIQUE, status TEXT)')
            db.execute("CREATE TABLE IF NOT EXISTS recording_details(job_id INTEGER PRIMARY KEY, detail TEXT NOT NULL)")
            db.execute("INSERT OR REPLACE INTO recording_details SELECT id, 'Application closed before recording finished' FROM jobs WHERE status='Recording'")
            db.execute("UPDATE jobs SET status='Interrupted' WHERE status='Recording'")
            db.execute('CREATE TABLE IF NOT EXISTS recording_details(job_id INTEGER PRIMARY KEY, detail TEXT NOT NULL)')
            db.execute('CREATE TABLE IF NOT EXISTS repeats(job_id INTEGER PRIMARY KEY, cadence TEXT, base TEXT, max_bytes INTEGER)')
            db.execute('CREATE TABLE IF NOT EXISTS series_rules(id INTEGER PRIMARY KEY, channel TEXT NOT NULL, title TEXT NOT NULL, url TEXT NOT NULL, folder TEXT NOT NULL, max_bytes INTEGER NOT NULL, enabled INTEGER NOT NULL DEFAULT 1)')
            db.execute('CREATE TABLE IF NOT EXISTS series_airings(rule_id INTEGER, start INTEGER, job_id INTEGER, PRIMARY KEY(rule_id,start))')
            db.execute('CREATE INDEX IF NOT EXISTS jobs_status_start_end ON jobs(status,start,end)')
            db.execute('CREATE INDEX IF NOT EXISTS jobs_url_start_end ON jobs(url,start,end)')
            db.execute('CREATE INDEX IF NOT EXISTS active_series_rules ON series_rules(id) WHERE enabled=1')
    def query(self,sql,args=()):
        with closing(sqlite3.connect(self.path,timeout=0.15)) as db, db:
            cur=db.execute(sql,args);return cur.fetchall()
    def add(self,title,url,start,end,destination,cadence="Once",max_bytes=0):
        if not math.isfinite(start) or not math.isfinite(end) or urlsplit(url).scheme not in ('http','https') or end<=start or end<=time.time() or not str(destination).lower().endswith('.elite'):raise ValueError('Invalid recording schedule')
        if Path(destination).is_symlink():raise ValueError('Destination exists')
        destination=str(Path(destination).resolve())
        if Path(destination).exists():raise ValueError('Destination exists')
        if cadence not in ('Once','Daily','Weekly') or max_bytes<0: raise ValueError('Invalid recording options')
        with closing(sqlite3.connect(self.path,timeout=0.15)) as db, db:
            cur=db.execute('INSERT INTO jobs(title,url,start,end,destination,status) VALUES(?,?,?,?,?,?)',(title,url,start,end,destination,'Scheduled'))
            db.execute('INSERT INTO repeats VALUES(?,?,?,?)',(cur.lastrowid,cadence,destination,max_bytes))
    def add_series(self,channel,title,url,folder,max_bytes=0):
        if not channel or not title.strip() or urlsplit(url).scheme not in ('http','https') or not Path(folder).is_dir() or max_bytes<0:
            raise ValueError('Invalid series rule')
        with closing(sqlite3.connect(self.path,timeout=0.15)) as db, db:
            if db.execute('SELECT 1 FROM series_rules WHERE channel=? AND title=? COLLATE NOCASE AND url=? AND enabled=1',(channel,title.strip(),url)).fetchone():
                raise ValueError('Series rule already exists')
            db.execute('INSERT INTO series_rules(channel,title,url,folder,max_bytes) VALUES(?,?,?,?,?)',(channel,title.strip(),url,str(Path(folder).resolve()),max_bytes))
    def series_rules(self):
        return self.query('SELECT id,channel,title,url,folder,max_bytes,enabled FROM series_rules ORDER BY id')
    def cancel_series(self,i):
        with closing(sqlite3.connect(self.path,timeout=0.15)) as db, db:
            db.execute('UPDATE series_rules SET enabled=0 WHERE id=?',(i,))
            db.execute("UPDATE jobs SET status='Cancelled' WHERE status='Scheduled' AND id IN (SELECT job_id FROM series_airings WHERE rule_id=?)",(i,))
    def sync_series(self,guide_window,now):
        # Exact title match on selected EPG channel; no inference of new versus rerun.
        for i,channel,title,url,folder,limit,enabled in self.query('SELECT id,channel,title,url,folder,max_bytes,enabled FROM series_rules WHERE enabled=1 ORDER BY id'):
            if not enabled or not Path(folder).is_dir():continue
            programs=guide_window([channel],int(now),int(now)+14*86400).get(channel,[])
            with closing(sqlite3.connect(self.path,timeout=0.15)) as db, db:
                for start,end,name,_ in programs:
                    if name.strip().casefold()!=title.casefold() or end<=now or end<=start:continue
                    existing=db.execute('SELECT j.id,j.status,j.end FROM series_airings a JOIN jobs j ON j.id=a.job_id WHERE a.rule_id=? AND a.start=?',(i,start)).fetchone()
                    if existing:
                        if existing[1]=='Scheduled' and existing[2]!=end:
                            db.execute("UPDATE jobs SET end=? WHERE id=? AND status='Scheduled'",(end,existing[0]))
                        continue
                    duplicate=db.execute('SELECT id FROM jobs WHERE url=? AND start=? AND end=?',(url,start,end)).fetchone()
                    if duplicate:continue
                    dest=str(Path(folder)/f'Series-{i}-{int(start)}.elite')
                    if Path(dest).exists() or Path(dest).is_symlink():continue
                    cur=db.execute('INSERT OR IGNORE INTO jobs(title,url,start,end,destination,status) VALUES(?,?,?,?,?,?)',(name,url,start,end,dest,'Scheduled'))
                    if cur.rowcount:
                        db.execute('INSERT INTO repeats VALUES(?,?,?,?)',(cur.lastrowid,'Once',dest,limit))
                        db.execute('INSERT INTO series_airings VALUES(?,?,?)',(i,start,cur.lastrowid))
    def claim(self,i):
        with closing(sqlite3.connect(self.path,timeout=0.15)) as db, db:
            return db.execute("UPDATE jobs SET status='Recording' WHERE id=? AND status='Scheduled'",(i,)).rowcount==1
    def options(self,i):
        rows=self.query('SELECT cadence,base,max_bytes FROM repeats WHERE job_id=?',(i,))
        return rows[0] if rows else ('Once','',0)
    def advance(self,now):
        # Advance terminal recurring jobs atomically; maintain local wall-clock time across DST.
        with closing(sqlite3.connect(self.path,timeout=0.15)) as db, db:
            rows=db.execute("SELECT j.id,j.title,j.url,j.start,j.end,r.cadence,r.base,r.max_bytes FROM jobs j JOIN repeats r ON r.job_id=j.id WHERE j.status IN ('Completed','Partial','Stopped','Failed','Interrupted','Missed','Storage limit') AND r.cadence!='Once'").fetchall()
            for i,title,url,start,end,cadence,base,limit in rows:
                step=timedelta(days=1 if cadence=='Daily' else 7)
                next_start=datetime.fromtimestamp(start)+step
                next_end=datetime.fromtimestamp(end)+step
                while next_end.timestamp()<=now:
                    next_start+=step;next_end+=step
                path=Path(base);dest=path.with_name(path.stem+'-'+next_start.strftime('%Y%m%d-%H%M')+f'-{i}'+path.suffix)
                cur=db.execute('INSERT INTO jobs(title,url,start,end,destination,status) VALUES(?,?,?,?,?,?)',(title,url,next_start.timestamp(),next_end.timestamp(),str(dest),'Scheduled'))
                db.execute('INSERT INTO repeats VALUES(?,?,?,?)',(cur.lastrowid,cadence,base,limit))
                db.execute('DELETE FROM repeats WHERE job_id=?',(i,))
    def conflicts(self):
        """Return overlapping scheduled/active jobs; UI can compare with connection limit."""
        rows=self.query("SELECT id,start,end FROM jobs WHERE status IN ('Scheduled','Recording') ORDER BY start,id")
        return overlap_counts(rows)
    def rows_with_cadence(self):
        return self.query("SELECT j.*, COALESCE(r.cadence,'Once') FROM jobs j LEFT JOIN repeats r ON r.job_id=j.id ORDER BY j.start,j.id")
    def rows(self):return self.query('SELECT * FROM jobs ORDER BY start,id')
    def status(self,i,status):self.query('UPDATE jobs SET status=? WHERE id=?',(status,i))
    def finish(self,i,status,detail=''):
        with closing(sqlite3.connect(self.path,timeout=0.15)) as db, db:
            db.execute('UPDATE jobs SET status=? WHERE id=?',(status,i))
            db.execute('INSERT OR REPLACE INTO recording_details VALUES(?,?)',(i,detail))
    def details(self):return dict(self.query('SELECT job_id,detail FROM recording_details'))
    def retry(self,i,now=None):
        now=time.time() if now is None else now
        with closing(sqlite3.connect(self.path,timeout=0.15)) as db, db:
            row=db.execute("SELECT destination,end FROM jobs WHERE id=? AND status IN ('Failed','Interrupted','Storage limit')",(i,)).fetchone()
            if not row or row[1]<=now or Path(row[0]).exists() or Path(row[0]).is_symlink():return False
            if db.execute("UPDATE jobs SET status='Scheduled' WHERE id=? AND status IN ('Failed','Interrupted','Storage limit') AND end>?",(i,now)).rowcount!=1:return False
            db.execute('DELETE FROM recording_details WHERE job_id=?',(i,))
            return True
    def reschedule(self,i,start,end,now=None):
        now=time.time() if now is None else now
        if not math.isfinite(start) or not math.isfinite(end) or end<=start or start<now:return False
        with closing(sqlite3.connect(self.path,timeout=0.15)) as db, db:
            return db.execute("UPDATE jobs SET start=?,end=? WHERE id=? AND status='Scheduled' AND id NOT IN (SELECT job_id FROM series_airings)",(start,end,i)).rowcount==1
    def history_summary(self):
        return dict(self.query('SELECT status,COUNT(*) FROM jobs GROUP BY status'))
    def cancel(self,i):self.query("UPDATE jobs SET status='Cancelled' WHERE id=? AND status='Scheduled'",(i,))
    def due(self,now,limit=1):
        with closing(sqlite3.connect(self.path,timeout=0.15)) as db, db:
            db.execute("INSERT OR REPLACE INTO recording_details SELECT id, 'Recording window expired before a recording slot became available' FROM jobs WHERE status='Scheduled' AND end<=?",(now,))
            db.execute("UPDATE jobs SET status='Missed' WHERE status='Scheduled' AND end<=?",(now,))
        self.advance(now)
        return self.query("SELECT * FROM jobs WHERE status='Scheduled' AND start<=? AND end>? ORDER BY start,id LIMIT ?",(now,now,max(0,min(4,int(limit)))))

def overlap_counts(rows):
    """Half-open recording intervals; range maximum in O(n log n)."""
    rows=[(i,a,b) for i,a,b in rows if a<b]
    if not rows:return {}
    events={}
    for _,a,b in rows:
        events[a]=events.get(a,0)+1;events[b]=events.get(b,0)-1
    points=sorted(events);active=0;size=1
    while size<len(points):size*=2
    tree=[0]*(2*size)
    for i,t in enumerate(points):
        active+=events[t];tree[size+i]=active
    for i in range(size-1,0,-1):tree[i]=max(tree[2*i],tree[2*i+1])
    result={}
    for i,a,b in rows:
        left=size+bisect_left(points,a);right=size+bisect_left(points,b);peak=0
        while left<right:
            if left%2:peak=max(peak,tree[left]);left+=1
            if right%2:right-=1;peak=max(peak,tree[right])
            left//=2;right//=2
        result[i]=peak
    return result

def failure_detail(exc):
    # Never expose exception strings: network errors can include playlist credentials.
    if isinstance(exc,urllib.error.HTTPError):
        if exc.code==403:return 'Provider HTTP 403 — access refused; check recording permission and connection limit'
        return f'Provider HTTP {exc.code}'
    if isinstance(exc,urllib.error.URLError):
        return 'Connection timed out' if isinstance(exc.reason,TimeoutError) else 'Provider connection failed'
    if isinstance(exc,TimeoutError):return 'Connection timed out'
    if isinstance(exc,PermissionError):return 'Recording folder permission denied'
    if isinstance(exc,FileExistsError):return 'Recording destination already exists'
    if isinstance(exc,FileNotFoundError):return 'Recording folder or encoder missing'
    if isinstance(exc,ValueError):return 'Unsupported or invalid recording stream'
    if isinstance(exc,OSError):return 'Recording I/O failure (check storage and connection)'
    if isinstance(exc,RuntimeError):return 'Recorder could not produce usable media'
    return 'Unexpected recording error'

def record_with_retry(url,dest,end,stop,max_bytes=0,recorder=None,progress=None):
    recorder=record if recorder is None else recorder
    for attempt in range(3):
        try:
            options={'max_bytes':max_bytes}
            if progress is not None:options['progress']=progress
            status=recorder(url,dest,end,stop,**options)
            return status,{'Partial':'Source ended before scheduled finish','Storage limit':'Recording reached configured size or free-space limit','Missed':'Recording window expired before capture began'}.get(status,'')
        except Exception as exc:
            transient=(isinstance(exc,urllib.error.HTTPError) and exc.code in (408,500,502,503,504)) or (isinstance(exc,urllib.error.URLError) and not isinstance(exc,urllib.error.HTTPError)) or isinstance(exc,TimeoutError)
            if stop.is_set():return 'Stopped','Cancelled during recording'
            if not transient or attempt==2 or Path(dest).exists() or time.time()+2>=end:return 'Failed',failure_detail(exc)
            if stop.wait(2):return 'Stopped','Cancelled during connection retry'
    return 'Failed','Connection retry exhausted'

def is_hls_manifest(data):
    """Distinguish a media HLS manifest from a catalog M3U or MPEG-TS bytes."""
    if data.startswith(b'\xef\xbb\xbf'):data=data[3:]
    lines=data.lstrip(b' \t\r\n').splitlines()
    return bool(lines and lines[0].strip()==b'#EXTM3U' and any(line.startswith(b'#EXT-X-') for line in lines[1:]))

def record(url,destination,end,stop,clock=time.time,opener=urllib.request.urlopen,max_bytes=0,reserve_bytes=64*1024*1024,progress=None):
    if stop.is_set():return 'Stopped'
    if clock()>=end:return 'Missed'
    if urlsplit(url).path.lower().endswith('.m3u8'):
        from hls_record import record_hls
        return record_hls(url,destination,end,stop,max_bytes=max_bytes,reserve_bytes=reserve_bytes,progress=progress)
    dest=Path(destination)
    if dest.exists() or dest.is_symlink():raise FileExistsError(dest)
    if shutil.disk_usage(dest.parent).free<reserve_bytes+188*3:return 'Storage limit'
    fd,tmp=tempfile.mkstemp(prefix='.dvr-',suffix='.partial',dir=dest.parent);os.close(fd)
    try:
        count=0;limited=False;interrupted=False;hls_url=None
        with opener(urllib.request.Request(url,headers={'Accept-Encoding':'identity'}),timeout=5) as src:
            # Validate media bytes rather than relying on inconsistent provider MIME labels.
            if stop.is_set():return 'Stopped'
            if clock()>=end:return 'Missed'
            # Reads can split TS packets. Retain only aligned, verified packets.
            pending=b''
            while len(pending)<188*5 and not stop.is_set() and clock()<end:
                data=src.read(188*5-len(pending))
                if not data:break
                pending+=data
            if stop.is_set():return 'Stopped'
            if clock()>=end:return 'Missed'
            if is_hls_manifest(pending):
                # Some provider endpoints are extensionless or redirect to a
                # manifest. Inspect the response body, not untrusted MIME labels;
                # release the probe connection before opening the HLS recorder.
                hls_url=getattr(src,'geturl',lambda:url)() or url
                if urlsplit(hls_url).scheme not in ('http','https'):raise ValueError('Invalid HLS redirect')
            else:
                if len(pending)<188*3 or any(pending[i]!=0x47 for i in range(0,188*3,188)):raise ValueError('Not MPEG-TS')
                with zipfile.ZipFile(tmp,'w',compression=zipfile.ZIP_STORED,allowZip64=True) as z,z.open('media.ts','w',force_zip64=True) as out:
                    while True:
                        full=len(pending)//188*188
                        if full:
                            valid=next((i for i in range(0,full,188) if pending[i]!=0x47),full)
                            available=max(0,shutil.disk_usage(dest.parent).free-reserve_bytes)
                            allowance=min(valid,available//188*188)
                            if max_bytes:allowance=min(allowance,max(0,(max_bytes-count)//188*188))
                            if allowance:
                                out.write(pending[:allowance]);count+=allowance
                                if progress:progress(count)
                            if allowance<valid:limited=True;break
                            if valid<full:interrupted=True;break
                            pending=pending[full:]
                        if stop.is_set() or clock()>=end:break
                        try:data=getattr(src,"read1",src.read)(CHUNK)
                        except (OSError,http.client.HTTPException):interrupted=True;break
                        if not data:
                            if pending:interrupted=True
                            break
                        pending+=data
                if not count and limited:return 'Storage limit'
        if hls_url is not None:
            from hls_record import record_hls
            return record_hls(hls_url,dest,end,stop,max_bytes=max_bytes,reserve_bytes=reserve_bytes,progress=progress)
        if not count:raise ValueError('Empty recording')
        # Exclusive publication: never overwrite a pre-existing archive.
        if os.name=="nt":os.rename(tmp,dest)
        else:os.link(tmp,dest)
        if limited:return 'Storage limit'
        if interrupted:return 'Partial'
        return 'Stopped' if stop.is_set() else 'Completed' if clock()>=end else 'Partial'
    finally:
        if os.path.exists(tmp):os.unlink(tmp)
