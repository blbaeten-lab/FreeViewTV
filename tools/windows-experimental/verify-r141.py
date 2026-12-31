"""Verify every member of exact R141 assembled source prior to extraction."""
import hashlib,json,stat,sys,zipfile
from pathlib import Path,PurePosixPath
ARCHIVE_EXPECTED="b6fbb96e5ba3f9294366c8c46edece79f62a3c80dfa66cf4663d379602ad03cc"
TREE_EXPECTED="6068a1421a319839d4a46322080765708010397f7885e6c11f9311d989133a4b"
def inventory(path):
    with zipfile.ZipFile(path) as z:
        if z.testzip() is not None: raise ValueError("source ZIP integrity")
        seen=set(); entries=[]
        for i in z.infolist():
            n=i.filename; p=PurePosixPath(n)
            if p.is_absolute() or ".." in p.parts or "\\" in n or ":" in n or n.casefold() in seen or stat.S_ISLNK(i.external_attr>>16): raise ValueError("unsafe or duplicate source path: "+n)
            seen.add(n.casefold())
            if not i.is_dir():
                b=z.read(i);entries.append([n,len(b),hashlib.sha256(b).hexdigest()])
    entries.sort()
    canonical=json.dumps(entries,ensure_ascii=True,separators=(",",":")).encode("ascii")
    return entries,hashlib.sha256(canonical).hexdigest()
if __name__=="__main__":
    if not all(len(x)==64 and all(c in "0123456789abcdef" for c in x) for x in (ARCHIVE_EXPECTED,TREE_EXPECTED)):
        raise SystemExit("R141 source pins not filled; validation refused")
    archive=Path(sys.argv[1]);target=Path(sys.argv[2]);evidence=Path(sys.argv[3])
    if target.exists():raise ValueError("source extraction target is not clean")
    evidence.mkdir(parents=True,exist_ok=True)
    entries,tree=inventory(archive)
    zipsha=hashlib.sha256(archive.read_bytes()).hexdigest()
    result={"source_archive_sha256":zipsha,"reference_archive_sha256":ARCHIVE_EXPECTED,"source_member_tree_sha256":tree,"expected_member_tree_sha256":TREE_EXPECTED,"files":len(entries)}
    (evidence/"source-provenance.json").write_text(json.dumps(result,indent=2)+"\n")
    # Cross-platform zip header/compressor bytes can vary. Every file name, size and SHA is pinned via this canonical digest.
    if tree!=TREE_EXPECTED:raise SystemExit("exact R141 source member inventory mismatch")
    (evidence/"source-member-sha256.json").write_text(json.dumps(entries,indent=2)+"\n")
    with zipfile.ZipFile(archive) as z:z.extractall(target)
    print(json.dumps(result,indent=2))
