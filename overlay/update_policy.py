"""Windows-only release discovery. Never executes or installs downloaded code."""
import json,re,urllib.request,urllib.error, socket
from update_manifest import read_manifest
import threading,time
CURRENT=504
REPO='https://github.com/blbaeten-lab/FreeViewTV'
API='https://api.github.com/repos/blbaeten-lab/FreeViewTV/releases'
MAX_BYTES=4*1024*1024

def update_error_message(error):
    """Classify failures without exposing URLs, tokens or server response bodies."""
    if isinstance(error,ManifestUnavailable):return str(error)
    if isinstance(error,urllib.error.HTTPError):
        if error.code in (401,404):return 'GitHub did not provide access to the release list (private or missing repository). Sign in through your browser and use the validated release or Actions artifact manually.'
        if error.code in (403,429):return 'GitHub denied the release request or applied a rate limit. The Windows update manifest could not be used. Ask the release administrator to publish a validated Windows release and windows-update.json, or use the signed-in browser for manual installation.'
        if error.code==422:return 'GitHub rejected the release-list request (HTTP 422), including the smaller-page retry. Check published Windows releases in your browser.'
        if error.code>=500:return 'GitHub release service is temporarily unavailable.'
        return f'GitHub returned HTTP {error.code}.'
    if isinstance(error,(TimeoutError,socket.timeout)):return 'The release request timed out. Check your network or use the browser.'
    if isinstance(error,urllib.error.URLError):return 'The release service could not be reached. Check your network or use the browser.'
    if isinstance(error,ValueError):return 'The release list was invalid or exceeded the safe scan limit. Use the browser to check releases.'
    return 'The update check could not be completed. Use the browser to check releases.'

def select_release(releases,current=CURRENT):
    if not isinstance(releases,list):raise ValueError('Invalid release response')
    candidates=[]
    for release in releases:
        if not isinstance(release,dict) or release.get('draft') is not False or release.get('prerelease') is not False:continue
        match=re.fullmatch(r'windows-([1-9][0-9]{0,8})',str(release.get('tag_name','')))
        if not match:continue
        version=int(match.group(1))
        if version<=current:continue
        filename=f'EliteVision-{version}-Windows-x64.zip'
        base=f'{REPO}/releases/download/windows-{version}/'
        assets=release.get('assets')
        if not isinstance(assets,list):continue
        names={}
        ambiguous=False
        for asset in assets:
            if not isinstance(asset,dict) or asset.get('name') not in (filename,filename+'.sha256'):continue
            name=asset['name']
            if name in names:ambiguous=True;break
            names[name]=asset.get('browser_download_url')
        if ambiguous:continue
        if names.get(filename)!=base+filename or names.get(filename+'.sha256')!=base+filename+'.sha256':continue
        candidates.append((version,f'{REPO}/releases/tag/windows-{version}'))
    return max(candidates,default=None)

def scan_releases(opener=None):
    """Scan bounded release pages, including Windows releases older than Android releases."""
    opener=opener or urllib.request.urlopen
    def scan(page_size):
        best=None
        for page in range(1,2000//page_size+1):
            req=urllib.request.Request(f'{API}?per_page={page_size}&page={page}',headers={'Accept':'application/vnd.github+json','X-GitHub-Api-Version':'2022-11-28','User-Agent':f'EliteVisionWindows/{CURRENT}'})
            with opener(req,timeout=10) as response:
                data=response.read(MAX_BYTES+1)
                headers=getattr(response,'headers',None)
                link=headers.get('Link','') if headers is not None else None
            if len(data)>MAX_BYTES:raise ValueError('Release response too large')
            releases=json.loads(data)
            candidate=select_release(releases)
            if candidate is not None and (best is None or candidate>best):best=candidate
            if (link is not None and not re.search(r'rel="next"',link)) or (link is None and len(releases)<page_size):return best
        raise ValueError('Release scan limit exceeded; check published releases manually')
    try:return scan(100)
    except urllib.error.HTTPError as error:
        if error.code!=422:raise
    # Restart discovery with smaller requests rather than report a partial scan.
    return scan(25)

# Cache only successful checks; never turn network failures into "up to date".
_UPDATE_CACHE_SECONDS=300
_cache_lock=threading.Lock()
_cached_check=None

def check_updates(opener=None, *, manifest_opener=None, clock=time.monotonic, allow_api_fallback=True, force_refresh=False, check_stale_manifest=False):
    """Prefer a fixed Windows manifest; older repositories retain API discovery.

    Injecting only the legacy opener preserves the release scanner test interface.
    The manifest is authoritative when valid; downloads still validate checksums.
    """
    global _cached_check
    if opener is not None and manifest_opener is None:
        return scan_releases(opener)
    use_cache=opener is None and manifest_opener is None
    with _cache_lock:
        now=clock()
        if use_cache and not force_refresh and _cached_check is not None and 0<=now-_cached_check[0]<_UPDATE_CACHE_SECONDS:
            return _cached_check[1]
        try:
            version=read_manifest(manifest_opener)
        except (OSError,ValueError,urllib.error.URLError):
            if not allow_api_fallback:raise
            result=scan_releases(opener)
        else:
            result=(version,f'{REPO}/releases/tag/windows-{version}') if version>CURRENT else None
            if result is None and allow_api_fallback and check_stale_manifest:
                result=scan_releases(opener)
        if use_cache:_cached_check=(clock(),result)
        return result

class ManifestUnavailable(Exception):
    """The authoritative update index could not be read."""


def check_published_update(manifest_opener=None, *, cancel=lambda:False):
    """Use the Windows manifest; retry temporary network failures once."""
    for attempt in range(2):
        if cancel():raise InterruptedError('Cancelled')
        try:
            version=read_manifest(manifest_opener)
        except (OSError, ValueError) as error:
            if cancel():raise InterruptedError('Cancelled')
            code=getattr(error,'code',None)
            transient=(code in (408,429,500,502,503,504) if isinstance(error,urllib.error.HTTPError)
                       else isinstance(error,(TimeoutError,ConnectionError,urllib.error.URLError)))
            if transient and attempt==0:
                for _ in range(5):
                    if cancel():raise InterruptedError('Cancelled')
                    time.sleep(.2)
                continue
            detail=f' (HTTP {code})' if isinstance(code,int) else ''
            raise ManifestUnavailable('Windows update manifest unavailable'+detail+'. Publish the runtime ZIP and checksum, then commit windows-update.json to main. No update status could be verified.') from None
        if cancel():raise InterruptedError('Cancelled')
        return (version,f'{REPO}/releases/tag/windows-{version}') if version>CURRENT else None

# Download only; no automatic execution or extraction of network content.
import hashlib,os,tempfile,time,shutil,http.client
from release_archive import validate_archive
from pathlib import Path
from urllib.parse import urlsplit
MAX_ARCHIVE=1024*1024*1024

class DownloadExhausted(OSError):
    pass

class DownloadDeadline(DownloadExhausted):
    pass

def checksum(data,filename):
    match=re.fullmatch(rb'([0-9a-fA-F]{64})[ \t]+\*?'+re.escape(filename.encode('ascii'))+rb'\r?\n?',data)
    if not match:raise ValueError('Invalid checksum file')
    return match.group(1).decode('ascii').lower()

class ReleaseRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self,req,fp,code,msg,headers,newurl):
        u=urlsplit(newurl)
        if u.scheme!='https' or u.hostname not in ('github.com','release-assets.githubusercontent.com','objects.githubusercontent.com') or u.username or u.password or u.port not in (None,443):
            raise ValueError('Unexpected release redirect')
        return super().redirect_request(req,fp,code,msg,headers,newurl)

def download_release(version,destination,cancel=lambda:False,progress=lambda n,total:None,opener=None,verified=None):
    if type(version) is not int or not CURRENT<version<=999999999:raise ValueError('Invalid update version')
    filename=f'EliteVision-{version}-Windows-x64.zip'
    base=f'{REPO}/releases/download/windows-{version}/'
    destination=Path(destination)
    if destination.name!=filename:raise ValueError('Unexpected destination filename')
    opener=opener or urllib.request.build_opener(ReleaseRedirect()).open
    def fetch(name):return opener(urllib.request.Request(base+name,headers={'User-Agent':f'EliteVisionWindows/{CURRENT}'}),timeout=15)
    if cancel():raise InterruptedError('Cancelled')
    if not destination.parent.is_dir():raise ValueError('Update destination is unavailable')
    if destination.exists() and not destination.is_file():raise ValueError('Invalid update destination')
    with fetch(filename+'.sha256') as r:expected=checksum(r.read(4097),filename)
    if cancel():raise InterruptedError('Cancelled')
    temporary=None
    try:
        with tempfile.NamedTemporaryFile(dir=destination.parent,prefix='.elite-update-',suffix='.part',delete=False) as f:
            temporary=Path(f.name)
            count=0;total=0;digest=hashlib.sha256();deadline=time.monotonic()+600
            for attempt in range(3):
                if cancel():raise InterruptedError('Cancelled')
                if time.monotonic()>deadline:raise DownloadDeadline('Download exceeded its ten-minute transfer deadline')
                headers={'User-Agent':f'EliteVisionWindows/{CURRENT}','Accept-Encoding':'identity'}
                if count:headers['Range']=f'bytes={count}-'
                try:
                    with opener(urllib.request.Request(base+filename,headers=headers),timeout=15) as r:
                        length=int(r.headers.get('Content-Length','0'))
                        if not 0<=length<=MAX_ARCHIVE:raise ValueError('Invalid download size')
                        status=getattr(r,'status',200)
                        if count and status==206:
                            m=re.fullmatch(r'bytes (\d+)-(\d+)/(\d+)',r.headers.get('Content-Range',''))
                            if not m or int(m[1])!=count or int(m[2])!=int(m[3])-1 or (total and total!=int(m[3])) or (length and length!=int(m[3])-count):raise ValueError('Invalid resume range')
                            total=int(m[3])
                        elif status==200:
                            # Server does not support ranges: restart, never append a full response.
                            if count:f.seek(0);f.truncate();count=0;digest=hashlib.sha256();progress(0,0)
                            total=length
                        else:raise ValueError('Unexpected update response')
                        if not 0<=total<=MAX_ARCHIVE:raise ValueError('Invalid download size')
                        if shutil.disk_usage(destination.parent).free<max(total-count,1):raise OSError('Insufficient storage for update')
                        while True:
                            if cancel():raise InterruptedError('Cancelled')
                            if time.monotonic()>deadline:raise DownloadDeadline('Download exceeded its ten-minute transfer deadline')
                            # read1 returns available data without waiting for a whole MiB.
                            chunk=getattr(r,'read1',r.read)(256*1024)
                            if not chunk:break
                            count+=len(chunk)
                            if count>MAX_ARCHIVE or (total and count>total):raise ValueError('Download exceeds declared size')
                            if not total and shutil.disk_usage(destination.parent).free<len(chunk):raise OSError('Insufficient storage for update')
                            digest.update(chunk);f.write(chunk);progress(count,total)
                        if not count or (total and count!=total):raise http.client.IncompleteRead(b'',max(0,total-count))
                    break
                except (TimeoutError,ConnectionError,http.client.IncompleteRead,urllib.error.URLError) as error:
                    if isinstance(error,urllib.error.HTTPError) and error.code not in (408,429,500,502,503,504):raise
                    if attempt==2:
                        if isinstance(error,http.client.IncompleteRead):raise ValueError('Incomplete update download') from error
                        raise DownloadExhausted("Connection failed after three attempts") from error
                    for _ in range(5*(attempt+1)):
                        if cancel():raise InterruptedError('Cancelled')
                        time.sleep(.2)
            f.flush();os.fsync(f.fileno())
        if not count or digest.hexdigest()!=expected:raise ValueError('Update integrity check failed')
        if cancel():raise InterruptedError('Cancelled')
        validate_archive(temporary,version,cancel)
        if cancel():raise InterruptedError('Cancelled')
        os.replace(temporary,destination);temporary=None
        if verified is not None:verified(expected)
        return str(destination)
    finally:
        if temporary is not None:temporary.unlink(missing_ok=True)


def preparation_error_message(error):
    if isinstance(error, urllib.error.HTTPError):
        return f'Update asset request failed (HTTP {error.code}). Check that the release archive and checksum are publicly accessible.'
    if isinstance(error, DownloadDeadline):
        return 'Update download exceeded its time limit. Try a faster connection or download the release manually.'
    if isinstance(error, (DownloadExhausted, TimeoutError, urllib.error.URLError)):
        return 'Update download connection failed. Check your network and retry.'
    if isinstance(error, FileExistsError):
        return 'A prepared update already exists. Start a new update check to retry.'
    if isinstance(error, ValueError):
        return 'The update failed integrity, size, or archive validation. Ask the publisher to rebuild and publish the complete package.'
    if isinstance(error, OSError) and 'Insufficient storage' in str(error):
        return 'Not enough free storage for the update. Free disk space and retry.'
    if isinstance(error, OSError):
        return 'Unable to write or extract the update. Check available disk space and folder permissions.'
    return 'Update preparation failed unexpectedly. No update was installed.'
