"""A QR code (ISO/IEC 18004) as an SVG, for the Account page's two-factor key: made here, so the key goes to no other
site and the page needs no library. One size, version 6-L: 41 modules a side, up to 134 bytes, in byte mode with mask 0,
which holds an otpauth:// address; every reader takes it."""

SIZE, DATA, CHECK, BLOCKS = 41, 136, 18, 2
LONGEST = DATA - 2  # the mode, the length and the end take two bytes
FORMAT = 0b111011111000100  # level L, mask 0, with its check bits

EXP = [1]
for _ in range(254):
    EXP.append(EXP[-1] << 1 ^ (0x11D if EXP[-1] & 0x80 else 0))
LOG = {x: i for i, x in enumerate(EXP)}


def _check(data: list[int]) -> list[int]:
    """[data]'s CHECK Reed-Solomon bytes."""
    gen = [1]
    for i in range(CHECK):
        gen = [a ^ (EXP[(LOG[b] + i) % 255] if b else 0) for a, b in zip([*gen, 0], [0, *gen])]
    rest = [*data, *[0] * CHECK]
    for i in range(len(data)):
        if lead := rest[i]:
            for j, g in enumerate(gen):
                rest[i + j] ^= EXP[(LOG[lead] + LOG[g]) % 255]
    return rest[len(data):]


def modules(text: str) -> list[list[bool]]:
    """The code's rows, True a dark module; ValueError for a text too long for it."""
    raw = text.encode()
    if len(raw) > LONGEST:
        raise ValueError("too long for this code")
    bits = f"0100{len(raw):08b}" + "".join(f"{b:08b}" for b in raw) + "0000"
    data = [int(bits[i:i + 8], 2) for i in range(0, len(bits), 8)]
    data += [(0xEC, 0x11)[i % 2] for i in range(DATA - len(data))]
    blocks = [data[i:i + DATA // BLOCKS] for i in range(0, DATA, DATA // BLOCKS)]
    words = [w for part in (blocks, [_check(b) for b in blocks]) for column in zip(*part) for w in column]
    stream = "".join(f"{w:08b}" for w in words) + "0" * 7

    grid: list[list[bool | None]] = [[None] * SIZE for _ in range(SIZE)]
    for top, left in ((0, 0), (0, SIZE - 7), (SIZE - 7, 0)):  # the three corners, each with its light border
        for y in range(-1, 8):
            for x in range(-1, 8):
                if 0 <= top + y < SIZE and 0 <= left + x < SIZE:
                    ring = max(abs(y - 3), abs(x - 3))
                    grid[top + y][left + x] = ring in (0, 1, 3)
    for y in range(-2, 3):  # version 6's one alignment mark
        for x in range(-2, 3):
            grid[34 + y][34 + x] = max(abs(y), abs(x)) != 1
    for i in range(8, SIZE - 8):
        grid[6][i] = grid[i][6] = i % 2 == 0
    for i in range(15):  # the format, twice
        bit = bool(FORMAT >> i & 1)
        y, x = (i if i < 6 else i + 1 if i < 8 else SIZE - 15 + i), (SIZE - 1 - i if i < 8 else 7 if i == 8 else 14 - i)
        grid[y][8], grid[8][x] = bit, bit
    grid[SIZE - 8][8] = True

    at = 0
    for right in (*range(SIZE - 1, 6, -2), *range(5, 0, -2)):  # two columns at a time, up then down, past the timing column
        up = (SIZE - 1 - right) // 2 % 2 == 0 if right > 6 else (right + 1) // 2 % 2 == 1
        for y in reversed(range(SIZE)) if up else range(SIZE):
            for x in (right, right - 1):
                if grid[y][x] is None:
                    grid[y][x] = (stream[at] == "1") != ((x + y) % 2 == 0)
                    at += 1
    return [[bool(m) for m in row] for row in grid]


def svg(text: str) -> str:
    """[text]'s code as an inline SVG, dark on white with the quiet border a reader needs; "" when it is too long."""
    try:
        rows = modules(text)
    except ValueError:
        return ""
    path = "".join(f"M{x + 4} {y + 4}h1v1h-1z" for y, row in enumerate(rows) for x, dark in enumerate(row) if dark)
    side = SIZE + 8
    return (f'<svg viewBox="0 0 {side} {side}" role="img" aria-label="QR code of the key" shape-rendering="crispEdges">'
            f'<path fill="#fff" d="M0 0h{side}v{side}H0z"/><path d="{path}"/></svg>')
