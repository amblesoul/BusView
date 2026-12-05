import re, sys
x = open(sys.argv[1], encoding='utf-8', errors='ignore').read()
m = re.search('text="' + sys.argv[2] + r'"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', x)
if m: print(str((int(m.group(1)) + int(m.group(3)) // 2)) + " " + str((int(m.group(2)) + int(m.group(4)) // 2)))
