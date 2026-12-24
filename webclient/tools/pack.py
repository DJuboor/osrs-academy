"""files.pack: the files the client reads beside itself, as academy.web.Main unpacks them. pack.py OUT DIR=PREFIX..."""
import pathlib, struct, sys

with open(sys.argv[1], "wb") as out:
    for spec in sys.argv[2:]:
        d, prefix = spec.split("=")
        for f in sorted(p for p in pathlib.Path(d).rglob("*") if p.is_file() and not p.name.startswith(".")):
            name, data = (prefix + f.relative_to(d).as_posix()).encode(), f.read_bytes()
            out.write(struct.pack(">i", len(name)) + name + struct.pack(">i", len(data)) + data)
