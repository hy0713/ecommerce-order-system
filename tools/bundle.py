"""Create a lossless archive of just the five Maven artifacts."""
import hashlib
import lzma
from pathlib import Path
import tarfile
import tempfile

from run import ROOT, SERVICES


def digest(stream):
    return hashlib.file_digest(stream, "sha256").hexdigest()


def verify(archive, expected):
    remaining = expected.copy()
    with tarfile.open(archive, "r|xz") as tar:
        for entry in tar:
            if not entry.isfile() or entry.name not in remaining:
                raise ValueError(f"Unexpected archive member: {entry.name}")
            with tar.extractfile(entry) as stream:
                if digest(stream) != remaining.pop(entry.name):
                    raise ValueError(f"Checksum mismatch: {entry.name}")
    if remaining:
        raise ValueError(f"Missing archive members: {list(remaining)}")


def pack(root=ROOT):
    jars = {}
    for module in ("common", *SERVICES):
        target = root / "backend" / f"shop-{module}" / "target"
        files = list(target.glob(f"shop-{module}-*.jar"))
        if len(files) != 1 or not files[0].is_file() or files[0].is_symlink():
            raise ValueError(f"Expected one JAR in {target}. Run Maven clean package.")
        jar = files[0]
        jars[jar.relative_to(root).as_posix()] = jar

    expected = {}
    for name, path in jars.items():
        with path.open("rb") as stream:
            expected[name] = digest(stream)
    output = root / "output" / "shop-backend.tar.xz"
    output.parent.mkdir(exist_ok=True)
    # A large dictionary spans adjacent service JARs with identical nested libraries.
    filters = [dict(id=lzma.FILTER_LZMA2, preset=1, dict_size=128 * 1024**2,
                    mf=lzma.MF_HC3, mode=lzma.MODE_FAST)]
    with tempfile.TemporaryDirectory(dir=output.parent) as tmp:
        archive = Path(tmp) / output.name
        with lzma.open(archive, "wb", filters=filters) as stream:
            with tarfile.open(fileobj=stream, mode="w|", format=tarfile.USTAR_FORMAT) as tar:
                for name, path in jars.items():
                    tar.add(path, arcname=name, recursive=False)
        verify(archive, expected)
        archive.replace(output)
    size = sum(path.stat().st_size for path in jars.values())
    print(f"Verified {len(jars)} JARs: {size:,} -> {output.stat().st_size:,} bytes")
    print(output)
    with output.open("rb") as stream:
        print("SHA-256:", digest(stream))


if __name__ == "__main__":
    pack()
