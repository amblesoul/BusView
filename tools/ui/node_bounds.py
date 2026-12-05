import re, sys
x = open(sys.argv[1], encoding='utf-8', errors='ignore').read()
# args: class-fragment, min-x (0 = any), max-top
cls, minx, maxtop = sys.argv[2], int(sys.argv[3]), int(sys.argv[4])
cands = []
for m in re.finditer(r'<node[^>]*class="([^"]*)"[^>]*clickable="true"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', x):
    if cls in m.group(1) and int(m.group(2)) >= minx and int(m.group(3)) <= maxtop:
        l, t, r, b = map(int, m.groups()[1:])
        cands.append((l + (r - l) // 2, t + (b - t) // 2))
if cands: print(str(cands[-1][0]) + " " + str(cands[-1][1]))
