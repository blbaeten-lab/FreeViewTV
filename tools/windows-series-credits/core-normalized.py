"""Platform-independent playlist, guide and playback state for Elite Vision Windows."""
import re, sqlite3, time, datetime, urllib.parse, unicodedata, xml.etree.ElementTree as ET
from pathlib import Path
from contextlib import closing
from imports import checked_lines, check_cancel, guide_stream, cancellable_sql
from browse_cache import BrowseCache
ATTR = re.compile(r'([\w-]+)="([^"]*)"')
EPISODE = re.compile(r'\bS\d{1,3}\s*E\d{1,3}\b', re.I)
def valid_url(value):
    if not isinstance(value,str) or any(c.isspace() or ord(c)<32 or ord(c)==127 for c in value):return False
    try:
        p=urllib.parse.urlsplit(value)
        port=p.port  # reject malformed or out-of-range ports
        return p.scheme in ('http','https','rtsp') and bool(p.hostname) and not p.username and not p.password
    except ValueError: return False

def poster_url(value,base=None):
    """Resolve only explicit HTTP(S) artwork against a known playlist address.
    Never use a media stream's host or propagate playlist credentials/query."""
    if not isinstance(value,str) or not value or any(c.isspace() or ord(c)<32 or ord(c)==127 for c in value):return ''
    try:
        p=urllib.parse.urlsplit(value)
        if p.fragment:return ''
        if p.scheme:return value if p.scheme in ('http','https') and valid_url(value) else ''
        if not base or not valid_url(base):return ''
        b=urllib.parse.urlsplit(base)
        if b.scheme not in ('http','https') or not p.path and not p.netloc:return ''
        clean=urllib.parse.urlunsplit((b.scheme,b.netloc,b.path,'',''))
        resolved=urllib.parse.urljoin(clean,value)
        return resolved if valid_url(resolved) and urllib.parse.urlsplit(resolved).scheme in ('http','https') else ''
    except ValueError:return ''

def xtream_url(server,user,password):
    server=server.strip().rstrip('/')
    if '://' not in server: server='https://'+server
    if not valid_url(server) or urllib.parse.urlsplit(server).scheme not in ('http','https') or not user.strip() or not password: raise ValueError('Invalid server or credentials')
    p=urllib.parse.urlsplit(server)
    if p.query or p.fragment: raise ValueError('Enter server address without query parameters')
    path=re.sub(r'/(get|player_api)\.php$','',p.path)
    return urllib.parse.urlunsplit((p.scheme,p.netloc,path+'/get.php',urllib.parse.urlencode(dict(username=user.strip(),password=password,type='m3u_plus',output='ts')),''))

def provider_guide_urls(address):
    if not valid_url(address):return []
    p=urllib.parse.urlsplit(address)
    if p.scheme not in ('http','https'):return []
    q=urllib.parse.parse_qs(p.query)
    if not q.get('username') or not q.get('password'):return []
    credentials=urllib.parse.urlencode({k:q[k][0] for k in ('username','password')})
    folder=p.path.rsplit('/',1)[0]
    return list(dict.fromkeys(urllib.parse.urlunsplit((p.scheme,p.netloc,path,credentials,'')) for path in (folder+'/xmltv.php','/xmltv.php')))

def playlist_guide_urls(line):
    if not line.strip().lstrip('\ufeff').startswith('#EXTM3U'):return []
    attrs=dict(ATTR.findall(line))
    return list(dict.fromkeys(url.strip() for key in ('url-tvg','x-tvg-url','tvg-url') for url in attrs.get(key,'').split(',') if valid_url(url.strip()) and urllib.parse.urlsplit(url.strip()).scheme in ('http','https')))[:20]

def media_kind(path,name,group):
    # Explicit provider routes take precedence over heuristic title/category matches.
    route=path.split('/')
    if len(route)>1 and route[1] in ('live','movie','series'):
        return {'live':'live','movie':'movies','series':'series'}[route[1]]
    # Xtream installations may be hosted below a reverse-proxy path.
    if len(route)>=5 and route[-4] in ('live','movie','series'):
        return {'live':'live','movie':'movies','series':'series'}[route[-4]]
    if '/series/' in path or EPISODE.search(name) or re.search(r'\b(series|tv shows?)\b',group):return 'series'
    if '/movie/' in path or re.search(r'\b(movies?|films?|vod)\b',group) or path.endswith(('.mp4','.mkv','.avi','.mov','.webm','.m4v','.mpg','.mpeg')):return 'movies'
    return 'live'

def _description_with_credits(description, attrs, fields):
    """Display bounded explicitly provided credits in the existing description field."""
    def names(keys):
        for key in keys:
            value=attrs.get(key,'')
            if not isinstance(value,str) or len(value)>4096:continue
            results=[];seen=set();length=0
            for raw in re.split(r'[,;|\r\n]',value,maxsplit=31):
                if len(raw)>192 or any(unicodedata.category(c) in ('Cc','Cf') and not c.isspace() for c in raw):continue
                name=' '.join(raw.split());lower=name.casefold()
                if not name or len(name)>96 or not any(c.isalpha() for c in name):continue
                if lower in ('n/a','na','n.a.','none','null','unknown','unavailable','not provided','unknown cast','unknown director') or lower.startswith(('no cast','no director')):continue
                if any(x in lower for x in ('://','www.','password=','username=','<','>','@','/','\\','=')):continue
                if lower in seen:continue
                if length+(2 if results else 0)+len(name)>600 or len(results)>=12:break
                seen.add(lower);length+=(2 if results else 0)+len(name);results.append(name)
            if results:return ', '.join(results)
        return ''
    blocks=[]
    for label,keys in fields:
        if re.search(r'(?im)^\s*'+label+r'\s*:',description):continue
        value=names(keys)
        if value:blocks.append(label+': '+value)
    return description+('\n\n' if description and blocks else '')+'\n'.join(blocks)

def movie_description_with_credits(description, attrs):
    return _description_with_credits(description,attrs,(('Cast',('cast','actors','actor','tvg-cast','tvg-actors')),('Director',('director','directors','tvg-director'))))

def series_description_with_credits(description, attrs):
    # Generic M3U credits describe the listed episode. Only explicitly series-scoped fields represent the show.
    return _description_with_credits(description,attrs,(
        ('Cast',('series-cast','series-actors')),('Director',('series-director',)),
        ('Episode cast',('cast','actors','actor','tvg-cast','tvg-actors')),
        ('Episode director',('director','directors','tvg-director'))))

def parse_m3u(lines,artwork_base=None):
    pending=None
    for raw in lines:
        line=raw.strip().lstrip('\ufeff')
        if line.startswith('#EXT-X-'): raise ValueError('This is a video manifest, not a channel playlist')
        if line.startswith('#EXTINF:'):
            quoted=False; split=len(line)
            for i,c in enumerate(line):
                if c=='"': quoted=not quoted
                elif c==',' and not quoted: split=i;break
            a=dict(ATTR.findall(line[:split])); name=line[split+1:].strip() or a.get('tvg-name') or 'Untitled'
            pending=(name,a)
        elif line and not line.startswith('#'):
            if valid_url(line):
                name,a=pending or ('Untitled',{})
                group=a.get('group-title') or 'Other'; path=urllib.parse.urlsplit(line).path.lower(); g=group.lower()
                kind=media_kind(path,name,g)
                logo=a.get('tvg-logo','')
                if artwork_base is not None:logo=poster_url(logo,artwork_base)
                description=a.get('tvg-description',a.get('description',''))
                if kind=='movies':description=movie_description_with_credits(description,a)
                elif kind=='series':description=series_description_with_credits(description,a)
                yield (kind,name,group,line,a.get('tvg-id',''),logo,description)
            pending=None

def xmltime(s):
    s=s.strip()
    if re.fullmatch(r'\d{14}',s):s+=' +0000'
    return int(datetime.datetime.strptime(s,'%Y%m%d%H%M%S %z').timestamp())

class Library:
    def __init__(self,path):
        self.db=sqlite3.connect(path,timeout=30)
        try:
            self.db.execute('PRAGMA journal_mode=WAL');self.db.execute('PRAGMA foreign_keys=ON')
            self.db.executescript('''CREATE TABLE IF NOT EXISTS sources(id INTEGER PRIMARY KEY,name TEXT NOT NULL);
            CREATE TABLE IF NOT EXISTS source_id_watermark(singleton INTEGER PRIMARY KEY CHECK(singleton=1),last_id INTEGER NOT NULL);
            INSERT OR IGNORE INTO source_id_watermark SELECT 1,COALESCE((SELECT MAX(id) FROM sources),0) WHERE NOT EXISTS(SELECT 1 FROM source_id_watermark WHERE singleton=1);
            CREATE TABLE IF NOT EXISTS source_inputs(source INTEGER PRIMARY KEY REFERENCES sources(id) ON DELETE CASCADE,mode TEXT NOT NULL,value TEXT NOT NULL);
            CREATE TABLE IF NOT EXISTS source_guides(source INTEGER NOT NULL REFERENCES sources(id) ON DELETE CASCADE,url TEXT NOT NULL,PRIMARY KEY(source,url));
            CREATE TABLE IF NOT EXISTS media(id INTEGER PRIMARY KEY,source INTEGER NOT NULL REFERENCES sources(id) ON DELETE CASCADE,kind TEXT NOT NULL,name TEXT NOT NULL,grp TEXT NOT NULL,url TEXT NOT NULL,tvg TEXT,logo TEXT,description TEXT,favorite INTEGER DEFAULT 0,resume INTEGER DEFAULT 0,UNIQUE(source,url));
            CREATE INDEX IF NOT EXISTS episode_scope ON media(source,grp) WHERE kind='series';
            CREATE INDEX IF NOT EXISTS browse ON media(kind,grp,name COLLATE NOCASE,id);
            CREATE INDEX IF NOT EXISTS browse_all ON media(kind,name COLLATE NOCASE,id);
            CREATE INDEX IF NOT EXISTS browse_categories ON media(kind,grp COLLATE NOCASE,grp);
            CREATE INDEX IF NOT EXISTS browse_favorites ON media(kind,name COLLATE NOCASE,id) WHERE favorite=1;
            CREATE INDEX IF NOT EXISTS browse_group_favorites ON media(kind,grp,name COLLATE NOCASE,id) WHERE favorite=1;
            CREATE TABLE IF NOT EXISTS media_id_watermark(singleton INTEGER PRIMARY KEY CHECK(singleton=1),last_id INTEGER NOT NULL);
            INSERT OR IGNORE INTO media_id_watermark SELECT 1,COALESCE((SELECT MAX(id) FROM media),0) WHERE NOT EXISTS(SELECT 1 FROM media_id_watermark WHERE singleton=1);
            CREATE TABLE IF NOT EXISTS guide(channel TEXT,start INTEGER,stop INTEGER,title TEXT,description TEXT,PRIMARY KEY(channel,start));
            CREATE INDEX IF NOT EXISTS guide_stop ON guide(channel,stop,start);''')
        except BaseException:
            self.db.close()
            raise
    def close(self): self.db.close()
    def source_input(self,source):
        return self.db.execute('SELECT mode,value FROM source_inputs WHERE source=?',(source,)).fetchone()
    def import_playlist(self,name,lines,cancel=lambda:False,refresh=None,source_input=None,artwork_base=None):
        check_cancel(cancel)
        with self.db:
            if refresh is None:
                # Serialize allocation with the first write in the transaction.
                self.db.execute('UPDATE source_id_watermark SET last_id=max(last_id,COALESCE((SELECT max(id) FROM sources),0))+1 WHERE singleton=1')
                source=self.db.execute('SELECT last_id FROM source_id_watermark WHERE singleton=1').fetchone()[0]
                self.db.execute('INSERT INTO sources(id,name) VALUES(?,?)',(source,name))
            else:
                source=refresh
                if not self.db.execute('SELECT 1 FROM sources WHERE id=?',(source,)).fetchone():raise ValueError('Playlist no longer exists')
                self.db.execute('DELETE FROM source_guides WHERE source=?',(source,))
                self.db.execute('CREATE TEMP TABLE IF NOT EXISTS refresh_seen(url TEXT PRIMARY KEY, id INTEGER, kind TEXT, name TEXT, grp TEXT, tvg TEXT, logo TEXT, description TEXT) WITHOUT ROWID')
                with cancellable_sql(self.db,cancel):
                    self.db.execute('DELETE FROM refresh_seen')
            def observed_lines():
                for line in checked_lines(lines,cancel):
                    for url in playlist_guide_urls(line):self.db.execute('INSERT OR IGNORE INTO source_guides VALUES(?,?)',(source,url))
                    yield line
            # Allocate IDs monotonically across successful imports, even after deletion.
            # A deferred resume or selected channel must never refer to a replacement title.
            last_id=self.db.execute('SELECT max(last_id,COALESCE((SELECT max(id) FROM media),0)) FROM media_id_watermark WHERE singleton=1').fetchone()[0]
            def allocated_rows():
                nonlocal last_id
                for row in parse_m3u(observed_lines(),artwork_base):
                    last_id+=1
                    yield (last_id,*row)
            if refresh is None:
                self.db.executemany('INSERT OR IGNORE INTO media(id,source,kind,name,grp,url,tvg,logo,description) VALUES(?,?,?,?,?,?,?,?,?)',((ident,source,*row) for ident,*row in allocated_rows()))
            else:
                # Stage and deduplicate in SQLite; avoid per-entry Python SQL round trips.
                self.db.executemany('INSERT OR IGNORE INTO refresh_seen(id,kind,name,grp,url,tvg,logo,description) VALUES(?,?,?,?,?,?,?,?)',allocated_rows())
                if not self.db.execute('SELECT 1 FROM refresh_seen LIMIT 1').fetchone():raise ValueError('No supported media entries found')
                check_cancel(cancel)
                with cancellable_sql(self.db,cancel):
                    self.db.execute("""INSERT INTO media(id,source,kind,name,grp,url,tvg,logo,description)
                    SELECT id,?,kind,name,grp,url,tvg,logo,description FROM refresh_seen WHERE 1
                    ON CONFLICT(source,url) DO UPDATE SET id=CASE WHEN media.kind=excluded.kind THEN media.id ELSE excluded.id END,resume=CASE WHEN media.kind=excluded.kind THEN media.resume ELSE 0 END,favorite=CASE WHEN media.kind=excluded.kind THEN media.favorite ELSE 0 END,kind=excluded.kind,name=excluded.name,grp=excluded.grp,tvg=excluded.tvg,logo=excluded.logo,description=excluded.description""",(source,))
                check_cancel(cancel)
                with cancellable_sql(self.db,cancel):
                    self.db.execute('DELETE FROM media WHERE source=? AND NOT EXISTS(SELECT 1 FROM refresh_seen WHERE url=media.url)',(source,))
                with cancellable_sql(self.db,cancel):
                    self.db.execute('DELETE FROM refresh_seen')
            self.db.execute('UPDATE media_id_watermark SET last_id=? WHERE singleton=1',(last_id,))
            with cancellable_sql(self.db,cancel):
                count=self.db.execute('SELECT count(*) FROM media WHERE source=?',(source,)).fetchone()[0]
            check_cancel(cancel)
            if not count:raise ValueError('No supported media entries found')
            if source_input is not None:
                self.db.execute('INSERT OR REPLACE INTO source_inputs VALUES(?,?,?)',(source,*source_input))
            check_cancel(cancel)
        return count
    def _cached(self, key, loader):
        if not hasattr(self,'_browse_cache'):self._browse_cache=BrowseCache()
        return self._browse_cache.get(self.db,key,loader)
    def groups(self,kind):
        return list(self._cached(('groups',kind),lambda:tuple(r[0] for r in self.db.execute('SELECT DISTINCT grp FROM media WHERE kind=? ORDER BY grp COLLATE NOCASE,grp',(kind,)))))
    def page(self,kind,group='',query='',favorites=False,offset=0,limit=100):
        sql='SELECT id,name,grp,tvg,description,favorite FROM media WHERE kind=?'; args=[kind]
        if group:sql+=' AND grp=?';args.append(group)
        if query:
            for term in query.split()[:8]:sql+=" AND name LIKE ? ESCAPE '\\'";args.append('%'+term.replace('\\','\\\\').replace('%','\\%').replace('_','\\_')+'%')
        if favorites:sql+=' AND favorite=1'
        params=(*args,max(1,min(limit,200)),max(0,offset))
        if not hasattr(self,'_page_cache'):self._page_cache=BrowseCache(8)
        return list(self._page_cache.get(self.db,(sql,params),lambda:tuple(self.db.execute(sql+' ORDER BY name COLLATE NOCASE,id LIMIT ? OFFSET ?',params))))
    def item(self,id): return self.db.execute('SELECT id,kind,name,url,resume,description FROM media WHERE id=?',(id,)).fetchone()
    def items_by_ids(self,ids):
        ids=tuple(dict.fromkeys(ids))
        if not ids:return []
        if len(ids)>4:raise ValueError('Too many selected channels')
        marks=','.join('?' for _ in ids)
        rows={r[0]:r for r in self.db.execute(f'SELECT id,kind,name,url,resume,description FROM media WHERE id IN ({marks})',ids)}
        return [rows.get(i) for i in ids]
    def artwork(self,ids):
        ids=list(dict.fromkeys(ids))
        if len(ids)>200:return self._artwork(ids)
        if not hasattr(self,'_artwork_cache'):self._artwork_cache=BrowseCache(8)
        return dict(self._artwork_cache.get(self.db,tuple(ids),lambda:tuple(self._artwork(ids).items())))
    def _artwork(self,ids):
        result={}
        for i in range(0,len(ids),200):
            batch=ids[i:i+200]
            for ident,logo,mode,base in self.db.execute('SELECT m.id,m.logo,i.mode,i.value FROM media m LEFT JOIN source_inputs i ON i.source=m.source WHERE m.id IN ('+','.join('?' for _ in batch)+')',batch):
                result[ident]=poster_url(logo,base if mode=='url' else None)
        return result
    def episodes(self,id):
        from catalog import episode,related
        row=self.db.execute("SELECT source,grp,name FROM media WHERE id=? AND kind='series'",(id,)).fetchone()
        if not row or not episode(row[2]):return []
        # Cache by parsed series identity, not episode ID. Keep source/category isolation.
        key=(row[0],row[1],episode(row[2])[0].casefold())
        if not hasattr(self,'_episode_cache'):self._episode_cache=BrowseCache(8)
        return list(self._episode_cache.get(self.db,key,lambda:tuple(related(self.db.execute("SELECT id,name FROM media WHERE source=? AND grp=? AND kind='series'",row[:2]),row[2]))))
    def favorite(self,id):
        with self.db:self.db.execute('UPDATE media SET favorite=1-favorite WHERE id=?',(id,))
    def save_resume(self,id,ms):
        self.save_resumes([(id,ms)])
    def save_resumes(self,updates):
        with self.db:self.db.executemany("UPDATE media SET resume=? WHERE id=? AND kind!='live'",((max(0,int(ms)),ident) for ident,ms in updates))
    def sources(self):return self.db.execute('SELECT id,name FROM sources ORDER BY id').fetchall()
    def guide_sources(self):
        rows=self.db.execute('SELECT DISTINCT s.name,g.url FROM source_guides g JOIN sources s ON s.id=g.source ORDER BY s.name,g.url').fetchall()
        for name,address in self.db.execute("SELECT s.name,i.value FROM sources s JOIN source_inputs i ON i.source=s.id WHERE i.mode='url' ORDER BY s.id"):
            rows.extend((name,url) for url in provider_guide_urls(address))
        return list(dict.fromkeys(rows))
    def remove_source(self,id):
        with self.db:self.db.execute('DELETE FROM sources WHERE id=?',(id,))
    def import_guide(self,path,cancel=lambda:False):
        check_cancel(cancel)
        count=0
        with self.db, guide_stream(path) as stream:
            # Replace schedules only for channels with valid incoming programmes.
            # All writes remain in the same transaction, including cancellation.
            seen=set()
            root=None;depth=0
            for event,el in ET.iterparse(stream,events=('start','end')):
                check_cancel(cancel)
                if root is None:
                    root=el
                    if root.tag!='tv':raise ValueError('Expected XMLTV tv root')
                if event=='start':depth+=1;continue
                if depth==2 and el.tag=='programme':
                    try:
                        ch=el.attrib['channel'].strip(); start=xmltime(el.attrib['start']);stop=xmltime(el.attrib['stop'])
                        if ch and stop>start:
                            if ch not in seen:
                                with cancellable_sql(self.db,cancel):
                                    self.db.execute('DELETE FROM guide WHERE channel=?',(ch,))
                                seen.add(ch)
                            self.db.execute('INSERT OR REPLACE INTO guide VALUES(?,?,?,?,?)',(ch,start,stop,' '.join(el.findtext('title','').split()),' '.join(el.findtext('desc','').split())));count+=1
                    except (KeyError,ValueError,OverflowError,OSError):pass
                # Discard every completed top-level element, including vendor metadata.
                if depth==2:
                    root.remove(el);el.clear()
                depth-=1
            check_cancel(cancel)
            if not count:raise ValueError('No valid guide programmes found')
        return count
    def guide_window(self,channels,start,end):
        channels=list(dict.fromkeys(c for c in channels if c))
        if end<=start:return {c:[] for c in channels}
        # Cache only bounded guide pages; return independent lists to callers.
        if len(channels)<=100 and end-start<=10800:
            cached=self._cached(('guide',tuple(channels),start,end),lambda:self._guide_window(channels,start,end))
            return {c:list(rows) for c,rows in cached.items()}
        return self._guide_window(channels,start,end)
    def _guide_window(self,channels,start,end):
        result={c:[] for c in channels}
        for i in range(0,len(channels),200):
            batch=channels[i:i+200]
            marks=','.join('?' for _ in batch)
            for ch,a,b,title,desc in self.db.execute(f'SELECT channel,start,stop,title,description FROM guide WHERE channel IN ({marks}) AND start<? AND stop>? ORDER BY channel,start',(*batch,end,start)):
                result[ch].append((a,b,title,desc))
        return result
    def now_next_many(self,channels,now):
        channels=list(dict.fromkeys(c for c in channels if c))
        if len(channels)<=100:
            return dict(self._cached(('now-next',tuple(channels),now),lambda:self._now_next_many(channels,now)))
        return self._now_next_many(channels,now)
    def _now_next_many(self,channels,now):
        result={}
        for i in range(0,len(channels),200):
            batch=channels[i:i+200];values=','.join('(?)' for _ in batch)
            sql=f"""WITH requested(channel) AS (VALUES {values})
            SELECT r.channel,
            (SELECT title FROM guide WHERE channel=r.channel AND start<=? AND stop>? ORDER BY start DESC LIMIT 1),
            (SELECT title FROM guide WHERE channel=r.channel AND start>? ORDER BY start LIMIT 1)
            FROM requested r"""
            for ch,current,nxt in self.db.execute(sql,(*batch,now,now,now)):result[ch]=(current or '',nxt or '')
        return result
    def now_next(self,ch,now):
        return self.now_next_many([ch],now).get(ch,('',''))

class Recovery:
    """Bounded same-source retries; startup is not counted as an interruption."""
    def __init__(self):self.reset()
    def reset(self):self.attempts=0;self.established=False;self.started=None;self.events=0;self.total=0;self.play_since=None
    def progressing(self,now):
        self.established=True
        if self.started is not None:self.total+=max(0,now-self.started);self.started=None
        if self.play_since is None:self.play_since=now
        if now-self.play_since>=30:self.attempts=0
    def observe_gap(self,now,last_progress):
        """Do not count a silent position gap as sustained playback for retry reset."""
        if self.play_since is not None and now-last_progress>=5:self.play_since=None
    def stalled(self,now):
        self.play_since=None
        if self.established and self.started is None:self.started=now;self.events+=1
    def boundary(self,now):
        if self.started is not None:self.total+=max(0,now-self.started)
        self.started=None;self.established=False;self.play_since=None
    def retry(self):
        self.play_since=None
        if self.attempts>=2:return None
        self.attempts+=1;return self.attempts*2
