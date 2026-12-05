import re, sys
x = open(sys.argv[1], encoding='utf-8', errors='ignore').read()
best = None
for m in re.finditer(r'<node[^>]*class="android.widget.ImageView"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', x):
    l, t, r, b = map(int, m.groups())
    w, h = r - l, b - t
    if l < 450 and t < 700 and 56 <= w <= 130 and 56 <= h <= 130:
        best = (l + w // 2, t + h // 2)
        break
print(str(best[0]) + " " + str(best[1]) if best else "")
