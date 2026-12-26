#!/usr/bin/env python3
"""The pieces of other builds' caches (rs575/ to rs2013/, osrs/) are packed: a .dat is in the archive of the nearest
folder above it that has one (rs601/frames.zip holds rs601/frames/, rs601.zip the rest of rs601/). A loose .dat wins over
the packed one, for the cache tool (src/Pieces.kt) as here.

  pieces.py pack [<folder>...]   every loose .dat into its archive, and removed; each <folder> gets an archive of its own
  pieces.py ls [<path>...]       the pieces at or under each path with their sizes; without one, the archives
  pieces.py unpack <path>...     those pieces as loose files, to look at or to edit; the archives keep them
  pieces.py remove <path>...     those pieces out of their archives, the loose ones too

Paths are from this folder (rs601/model/52274.dat). The same pieces always pack to the same bytes: in order, with one
fixed time, and stored as they are, for git compresses an archive itself and keeps a later change of it as a difference."""
import io, os, sys, zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
LIMIT = 40 << 20  # bytes an archive: the repository's public host warns at 50 MB
_zips = {}


def _at(path): return os.path.join(HERE, path)


def _files(ending):
    """Every file of the builds' folders and beside them whose name ends so, from HERE, without the ending."""
    for d, dirs, files in os.walk(HERE):
        if d == HERE: dirs[:] = [x for x in dirs if x == 'osrs' or x.startswith('rs')]
        for f in files:
            if f.endswith(ending): yield os.path.relpath(os.path.join(d, f), HERE)[:-len(ending)]


def _zip(folder):
    """The open archive of [folder], or None."""
    if folder not in _zips: _zips[folder] = zipfile.ZipFile(_at(folder + '.zip')) if os.path.exists(_at(folder + '.zip')) else None
    return _zips[folder]


def _home(path, has):
    """The nearest folder above [path] that [has] an archive, or ''."""
    path = os.path.dirname(path)
    while path and not has(path): path = os.path.dirname(path)
    return path


def read(path):
    """The piece at [path] (from HERE), loose or packed, or None."""
    if os.path.exists(_at(path)):
        with open(_at(path), 'rb') as f: return f.read()
    home = _home(path, _zip)
    name = path[len(home) + 1:]
    return _zip(home).read(name) if home and name in _zip(home).NameToInfo else None


def save(path, data):
    """Writes [data] to the file [path] (an exporter's), unless that piece is here already, loose or packed."""
    if read(os.path.relpath(path, HERE)) != data:
        os.makedirs(os.path.dirname(path), exist_ok=True)
        with open(path, 'wb') as f: f.write(data)


def loose(): return {p + '.dat' for p in _files('.dat')}


def packed(): return {'%s/%s' % (a, n) for a in _files('.zip') for n in _zip(a).namelist()}


def under(paths, pieces):
    """Those of [pieces] at or under [paths]."""
    paths = [os.path.normpath(p) for p in paths]
    found = sorted(p for p in pieces if any(p == q or p.startswith(q + '/') for q in paths))
    if not found: sys.exit('no piece at %s' % ' '.join(paths))
    return found


def write(folders, paths):
    """Lays the pieces at [paths] out over the archives of [folders]; an archive that would not change is left alone."""
    inside = {f: [] for f in folders}
    for p in sorted(paths): inside[_home(p, inside.__contains__)].append(p)
    new = {}
    for folder, ps in inside.items():
        out = io.BytesIO()
        with zipfile.ZipFile(out, 'w') as z:
            for p in ps:
                i = zipfile.ZipInfo(p[len(folder) + 1:])
                i.create_system, i.external_attr = 3, 0o644 << 16
                z.writestr(i, read(p))
        if out.tell() > LIMIT: sys.exit('%s.zip would be over %d MB: give a folder in it its own archive (pack <folder>)' % (folder, LIMIT >> 20))
        new[folder] = out.getvalue()
    for folder, data in sorted(new.items()):
        out = _at(folder + '.zip')
        if os.path.exists(out):
            with open(out, 'rb') as f:
                if f.read() == data: continue
        with open(out + '.part', 'wb') as f: f.write(data)
        os.replace(out + '.part', out)
        print('%s.zip: %d pieces, %d KB' % (folder, len(inside[folder]), len(data) >> 10))


def clear(paths):
    """Removes loose files, and the folders that leaves empty."""
    for p in paths:
        os.remove(_at(p))
        while (p := os.path.dirname(p)) and not os.listdir(_at(p)): os.rmdir(_at(p))


def main():
    cmd, args = (sys.argv[1], sys.argv[2:]) if len(sys.argv) > 1 else ('', [])
    if cmd == 'pack':
        new, pieces = loose(), packed() | loose()
        own = {os.path.normpath(a) for a in args if under([a], pieces)}
        write({*_files('.zip'), *own, *(p.split('/')[0] for p in new)}, pieces)
        clear(new)
    elif cmd == 'remove' and args:
        gone = set(under(args, packed() | loose()))
        write(set(_files('.zip')), packed() - gone)
        clear(gone & loose())
    elif cmd == 'unpack' and args:
        for p in under(args, packed()):
            data = read(p)
            os.makedirs(os.path.dirname(_at(p)), exist_ok=True)
            with open(_at(p), 'wb') as f: f.write(data)
    elif cmd == 'ls' and args:
        for p in under(args, packed() | loose()): print('%8d  %s%s' % (len(read(p)), p, '  (loose)' if os.path.exists(_at(p)) else ''))
    elif cmd == 'ls':
        for a in sorted(_files('.zip')): print('%6d KB %6d pieces  %s.zip' % (os.path.getsize(_at(a + '.zip')) >> 10, len(_zip(a).namelist()), a))
    else: sys.exit(__doc__)


if __name__ == '__main__': main()
