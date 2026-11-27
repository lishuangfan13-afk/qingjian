"""Verify and stage the pinned sherpa-onnx AAR and streaming X-ASR weights."""

from __future__ import annotations

import hashlib
import shutil
import sys
import tarfile
import tempfile
import urllib.request
from pathlib import Path, PurePosixPath


RELEASES = "https://github.com/k2-fsa/sherpa-onnx/releases/download"
AAR = "sherpa-onnx-2.0.3.aar"
AAR_SHA256 = "4c766e2e74c9d33d595338c21fe3b305c73ba45d47e96a235675c33142a2ec50"
MODEL = "sherpa-onnx-x-asr-160ms-streaming-zipformer-transducer-zh-en-punct-int8-2026-06-05"
MODEL_SHA256 = "8a6fca056e1a342546edd78be4d50274e2c01898e7b8ae8fc336f6410319c399"
MODEL_FILES = ("encoder.int8.onnx", "decoder.onnx", "joiner.int8.onnx", "tokens.txt")


def sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest()


def download(cache: Path, tag: str, name: str, expected: str) -> Path:
    path = cache / name
    if path.is_file() and sha256(path) == expected:
        return path
    request = urllib.request.Request(f"{RELEASES}/{tag}/{name}", headers={"User-Agent": "Qingjian-ASR-Build"})
    with tempfile.TemporaryDirectory(dir=cache) as temporary:
        partial = Path(temporary) / name
        print(f"Downloading {name}", flush=True)
        with urllib.request.urlopen(request, timeout=90) as response, partial.open("wb") as stream:
            shutil.copyfileobj(response, stream)
        if sha256(partial) != expected:
            raise ValueError(f"SHA-256 mismatch for {name}")
        partial.replace(path)
    return path


def stage_model(archive: Path, target: Path) -> None:
    expected = {PurePosixPath(MODEL, name): name for name in MODEL_FILES}
    with tempfile.TemporaryDirectory(dir=target.parent) as temporary:
        staged = Path(temporary)
        with tarfile.open(archive, "r|bz2") as bundle:
            for member in bundle:
                name = expected.get(PurePosixPath(member.name))
                if name is None:
                    continue
                if not member.isfile() or member.size <= 0 or (staged / name).exists():
                    raise ValueError(f"Invalid model archive member: {name}")
                source = bundle.extractfile(member)
                if source is None:
                    raise ValueError(f"Unreadable model archive member: {name}")
                with source, (staged / name).open("wb") as stream:
                    shutil.copyfileobj(source, stream)
        if any(not (staged / name).is_file() for name in MODEL_FILES):
            raise ValueError("The X-ASR archive is missing a required model file")
        target.mkdir(exist_ok=True)
        for name in MODEL_FILES:
            (staged / name).replace(target / name)


def main(cache: Path, output: Path) -> None:
    cache.mkdir(parents=True, exist_ok=True)
    aar = download(cache, "v2.0.3", AAR, AAR_SHA256)
    model = download(cache, "asr-models", f"{MODEL}.tar.bz2", MODEL_SHA256)
    speech_assets = output / "assets" / "speech"
    speech_assets.parent.mkdir(parents=True, exist_ok=True)
    stage_model(model, speech_assets)
    shutil.copyfile(aar, output / "sherpa-onnx.aar")


if __name__ == "__main__":
    main(Path(sys.argv[1]), Path(sys.argv[2]))
