"""Require exactly one native smoke PASS with measured codec/output evidence; never infer success from process start."""
import json,re,sys
from pathlib import Path
log=Path(sys.argv[1]).read_text(errors="replace")
passes=re.findall(r"EliteVlcSmoke\s*:\s*PASS (\{[^\n]+\})",log)
if re.search(r"EliteVlcSmoke\s*:\s*FAIL ",log) or len(passes)!=1:
    raise SystemExit("Native smoke missing single valid PASS or reports FAIL")
e=json.loads(passes[0])
if not (e.get("abi")=="x86_64" and all(e.get(k) is True for k in ("playing","endReached","h264","aac"))
        and all(type(e.get(k)) is int and e[k]>=v for k,v in {"vout":1,"timeMs":3000,"decodedVideo":10,"decodedAudio":1,"displayedPictures":5}.items())):
    raise SystemExit("Native playback output evidence inadequate")
Path(sys.argv[2]).write_text(json.dumps(e,indent=2)+"\n")
print(json.dumps(e,indent=2))
