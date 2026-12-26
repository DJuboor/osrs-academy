# The cache tool

Builds the game cache (`server/data/cache`, never committed) from the first commit's (`base/`) by every edit in `src/`:
`just server cache`. What it does and how an edit is checked: [server/README.md](../../README.md), The game cache.

| Here | What it is |
|---|---|
| `base/` | The build-530 cache every build starts from (Git LFS, never rewritten) |
| `src/` | The edits, in Kotlin (`Edits.kt` and its neighbours) |
| `rs575`, `rs601` (and `rs601/634`), `rs634`, `rs699`, `rs2013`, `osrs` | Pieces of other builds' caches the edits read: definitions, models, frames, map squares, sounds. Packed, as below |
| `models/` | Models by name, as loose files |
| `ids/` | The ids ported pieces were first given, which they keep |
| `rs*_cache.py`, `rs634_*.py`, `osrs_cache.py` | The exporters that write the pieces |

## Pieces and their archives

A piece is one `.dat` file at `<build>/<kind>/<id>.dat`. There are a hundred thousand, so they are kept in zip archives: a
piece is in the archive of the nearest folder above it that has one. `rs601/frames.zip` holds `rs601/frames/`; `rs601.zip`
holds the rest of `rs601/`. Each build's frames, models, map squares and music have an archive of their own.

A loose file at the piece's own path wins over the packed one, so a piece is added or changed by putting the file there.

From this folder:

```sh
python3 pieces.py ls                        # the archives
python3 pieces.py ls rs601/loc rs601/model/52274.dat   # what is in one, with sizes
python3 pieces.py unpack rs601/model/52274.dat         # as a loose file, to look at or to edit
python3 pieces.py remove rs601/model/52274.dat         # out of its archive
python3 pieces.py pack                      # every loose piece into its archive (just server cache-pack)
```

- **Add a piece:** run its exporter, or put the file at its path (`rs601/model/52274.dat`), then `just server cache`. The
  exporters write loose files, and all but `osrs_cache.py` leave out what is here already, loose or packed.
- **On a branch, commit the loose files.** Two branches that both rewrote one archive cannot be merged; loose files can.
  After the merge, `just server cache-pack` packs them: commit the archives and the loose files' removal together. A
  piece a branch deleted is taken out with `pieces.py remove`.
- **A new build's folder** gets one archive. `pieces.py pack rs700/frames` gives a folder its own, which an archive over
  40 MB must be split into (the public host of the repository warns at 50).
- The same pieces always pack to the same bytes. A changed piece, loose or packed, makes `build.sh` build again.
- `.txt` and `.pack` files stay as they are (`rs2013/map/*.pack` are whole squares, compressed already).
