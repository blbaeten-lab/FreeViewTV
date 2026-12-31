"""Compare actual rebuilt native payload / source input records against a prior audited candidate."""
import hashlib
import json
import sys
import zipfile
from pathlib import Path


def sha(data):
    return hashlib.sha256(data).hexdigest()


def file_sha(path):
    with path.open("rb") as f:
        return hashlib.file_digest(f, "sha256").hexdigest()


def compare_map(before, after):
    return {"matches": before == after,
            "missing": sorted(set(before) - set(after)),
            "extra": sorted(set(after) - set(before)),
            "changed": sorted(k for k in set(before) & set(after) if before[k] != after[k])}


def hash_lines(path):
    rows = {}
    for line in path.read_text().splitlines():
        digest, rel = line.split(None, 1)
        if len(digest) != 64 or rel in rows:
            raise ValueError("unexpected hash list")
        rows[rel] = digest
    return rows


def compare(baseline, candidate, evidence):
    before = json.loads(baseline.read_text())
    with zipfile.ZipFile(candidate) as z:
        entries = [e for e in z.infolist() if not e.is_dir()]
        if len({e.filename for e in entries}) != len(entries):
            raise ValueError("duplicate candidate entry")
        after = {e.filename: {"size": e.file_size, "sha256": sha(z.read(e))} for e in entries}
    source = json.loads((evidence / "source-tree-identity.json").read_text())
    tar_hashes = {key: (evidence / ("source-" + key + "-archive.sha256")).read_text().split()[0] for key in before["archive_tar_sha256"]}
    trees = compare_map(before["trees"], source["trees"])
    tar = compare_map(before["archive_tar_sha256"], tar_hashes)
    raw_contrib = compare_map(before["contrib_downloads"], hash_lines(evidence / "contrib-downloads.sha256"))
    native = compare_map({k:v for k,v in before["aar_entries"].items() if k.endswith(".so")},
                         {k:v for k,v in after.items() if k.endswith(".so")})
    all_entries = compare_map(before["aar_entries"], after)
    aar = file_sha(candidate)
    source_content_match = trees["matches"] and raw_contrib["matches"]
    out = {"classification": "comparison only; not legal clearance or a release",
           "prior": {"run_id": before["run_id"], "artifact_id": before["artifact_id"], "aar_sha256": before["aar_sha256"]},
           "rebuilt_aar_sha256": aar, "aar_byte_identical": aar == before["aar_sha256"],
           "native_entries": native, "all_aar_entries": all_entries,
           "source_trees": trees, "git_archive_tar_bytes": tar, "raw_contrib_files": raw_contrib,
           "source_tree_and_contrib_bytes_match": source_content_match}
    # Git-generated patched commit metadata/tar timestamp may differ even when trees match.
    # Do not call a native-only match a byte-for-byte AAR reproduction.
    if not source_content_match:
        out["outcome"] = "SOURCE_INPUTS_DIFFER"
    elif out["aar_byte_identical"]:
        out["outcome"] = "AAR_BYTES_MATCH_FOR_THIS_REBUILD"
    elif native["matches"]:
        out["outcome"] = "NATIVE_BYTES_MATCH_AAR_BYTES_DIFFER"
    else:
        out["outcome"] = "NATIVE_BYTES_DIFFER"
    return out


if __name__ == "__main__":
    if len(sys.argv) != 4:
        raise SystemExit("Usage: compare-baseline.py BASELINE_JSON AAR EVIDENCE")
    base, aar, ev = map(Path, sys.argv[1:])
    result = compare(base, aar, ev)
    (ev / "baseline-comparison.json").write_text(json.dumps(result, indent=2) + "\n")
    print(json.dumps(result, indent=2))
