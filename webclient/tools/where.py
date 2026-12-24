"""Names for the numbers in a browser's Java stack trace (FakeClass.fakeMethod:N, a byte of client.wasm of a debug build):
where.py client.wasm < console output"""
import bisect, re, sys

d, p = open(sys.argv[1], "rb").read(), 8


def leb() -> int:
    global p
    v = s = 0
    while True:
        b = d[p]; p += 1
        v |= (b & 127) << s; s += 7
        if b < 128:
            return v


starts, imports, names = [], 0, {}
while p < len(d):
    kind = d[p]; p += 1
    size = leb(); end = p + size
    if kind == 10:
        for _ in range(leb()):
            n = leb(); starts.append(p); p += n
    elif kind == 0:
        n = leb(); name = d[p:p + n]; p += n
        if name == b"name":
            while p < end:
                sub = d[p]; p += 1
                stop = leb() + p
                if sub == 1:
                    for _ in range(leb()):
                        i = leb(); n = leb(); names[i] = d[p:p + n].decode(); p += n
                p = stop
    p = end
first = max(names) + 1 - len(starts) if names else 0


def name(m: re.Match) -> str:
    i = bisect.bisect_right(starts, int(m[1])) - 1
    return "\n    at " + names.get(i + first, f"function {i + first}")


for line in sys.stdin:
    print(re.sub(r"(?:\[error\])?\s*(?:at )?java\.lang\.Throwable\$FakeClass\.fakeMethod(?::|\(Throwable\.java:)(\d+)\)?", name, line), end="")
