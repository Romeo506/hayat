#!/usr/bin/env python3
"""Locate the HAYAT REMOTE Gradle project, safely extracting a supplied ZIP if there is one.

Order of preference:
  1. ZIP_INPUT (workflow_dispatch input: path to a ZIP inside the repo)
  2. a hayat-remote*.zip at the repository root (HAYAT-project.zip is a different project and is ignored)
  3. the hayat-remote/ directory

Writes project_dir=<path> to $GITHUB_OUTPUT.
"""
import os
import pathlib
import shutil
import sys
import zipfile

MAX_TOTAL_BYTES = 1_500_000_000
repo = pathlib.Path.cwd().resolve()
zip_input = os.environ.get("ZIP_INPUT", "").strip()


def fail(msg: str):
    print(f"::error title=HAYAT REMOTE project not found::{msg}")
    sys.exit(1)


def is_project(d: pathlib.Path) -> bool:
    return (d / "settings.gradle.kts").is_file() or (d / "settings.gradle").is_file()


def find_root(base: pathlib.Path):
    """Return the shallowest directory under base holding settings.gradle(.kts); this removes
    unnecessary nesting such as my-zip/hayat-remote/hayat-remote/."""
    if is_project(base):
        return base
    found = []
    for pattern in ("settings.gradle.kts", "settings.gradle"):
        for p in base.rglob(pattern):
            if "__MACOSX" not in p.parts:
                found.append(p.parent)
    if not found:
        return None
    return min(found, key=lambda p: len(p.relative_to(base).parts))


def safe_extract(zip_path: pathlib.Path, dest: pathlib.Path):
    if dest.exists():
        shutil.rmtree(dest)
    dest.mkdir(parents=True)
    dest = dest.resolve()
    with zipfile.ZipFile(zip_path) as z:
        total = 0
        for info in z.infolist():
            name = info.filename
            parts = pathlib.PurePosixPath(name).parts
            if name.startswith("/") or ".." in parts or "\\" in name:
                fail(f"Unsafe path in ZIP: {name}")
            if (info.external_attr >> 16) & 0o170000 == 0o120000:
                fail(f"Symlinks are not allowed in the ZIP: {name}")
            total += info.file_size
            if total > MAX_TOTAL_BYTES:
                fail("ZIP expands to more than 1.5 GB; refusing to extract")
            target = (dest / name).resolve()
            if target != dest and dest not in target.parents:
                fail(f"ZIP entry escapes the extraction directory: {name}")
        z.extractall(dest)
    print(f"Extracted {zip_path.name} ({total} bytes) to {dest}")


chosen = None
if zip_input:
    candidate = (repo / zip_input).resolve()
    if repo not in candidate.parents or not candidate.is_file():
        fail(f"project_zip '{zip_input}' is not a file inside the repository")
    chosen = candidate
else:
    zips = sorted(p for p in repo.glob("*.zip") if p.name.lower().startswith("hayat-remote"))
    if zips:
        chosen = zips[-1]

if chosen is not None:
    dest = repo / "_extracted_project"
    safe_extract(chosen, dest)
    root = find_root(dest)
    if root is None:
        fail(f"{chosen.name} contains no settings.gradle(.kts)")
else:
    base = repo / "hayat-remote"
    root = find_root(base) if base.is_dir() else None
    if root is None:
        fail("No hayat-remote*.zip at the repo root and no hayat-remote/ project directory")

print(f"Project directory: {root}")
with open(os.environ["GITHUB_OUTPUT"], "a", encoding="utf-8") as out:
    out.write(f"project_dir={root}\n")
