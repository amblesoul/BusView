import re, sys
x = open(sys.argv[1], encoding='utf-8', errors='ignore').read()
for m in re.finditer(r'text="Hidden"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', x):
    print(str((int(m.group(1)) + int(m.group(3)) // 2)) + " " + str((int(m.group(2)) + int(m.group(4)) // 2)))
