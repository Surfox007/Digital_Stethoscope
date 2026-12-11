"""Sort the \\bibitem entries so references are numbered in order of first citation."""
import re, sys
p = "spondon_report.tex"
s = open(p).read()
a, b = s.index("%BIB-START\n") + len("%BIB-START\n"), s.index("%BIB-END")
items = {}
for line in s[a:b].strip().split("\n"):
    k = re.match(r"\\bibitem\{([^}]+)\}", line).group(1)
    items[k] = line
body = s[:s.index("\\begin{thebibliography}")]
order = []
for m in re.finditer(r"\\cite\{([^}]+)\}", body):
    for k in m.group(1).split(","):
        k = k.strip()
        if k not in order:
            order.append(k)
missing = [k for k in order if k not in items]
unused = [k for k in items if k not in order]
if missing: sys.exit(f"cited but not defined: {missing}")
if unused: print("defined but never cited (dropped):", unused)
s = s[:a] + "\n".join(items[k] for k in order) + "\n" + s[b:]
open(p, "w").write(s)
print(len(order), "references, in order of first citation")
