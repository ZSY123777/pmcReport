# -*- coding: utf-8 -*-
import io, re

p = r"budget/src/pages/orgChart/views/Home.vue"
s = io.open(p, encoding="utf-8").read()
head = io.open(r"budget/src/pages/orgChart/views/Home.vue.head", encoding="utf-8-sig").read()

def classes(tag_src):
    used = set()
    for m in re.finditer(r'class="([^"]+)"', tag_src):
        used.update(m.group(1).split())
    for m in re.finditer(r":class=\"([^\"]+)\"", tag_src):
        used.update(re.findall(r"'([\w-]+)'", m.group(1)))
    return {c for c in used if c and not c.startswith("el-")}

def style_classes(src):
    i = src.index("<style")
    return set(re.findall(r"\.([A-Za-z][\w-]*)", src[i:])), src[i:]

sty_new, new_sty_src = style_classes(s)
i = s.index("<style")
new_used = classes(s[:i])

out = []
out.append("=== 当前 Home.vue：模板用了但样式没定义 ===")
for c in sorted(new_used - sty_new):
    out.append("   .%s" % c)

head_sty, head_sty_src = style_classes(head)
i2 = head.index("<style")
head_used = classes(head[:i2])
out.append("")
out.append("=== .head 旧版：模板用了但样式没定义 ===")
for c in sorted(head_used - head_sty):
    out.append("   .%s" % c)

out.append("")
out.append("=== 旧版有样式、新版丢了的 class ===")
for c in sorted(head_sty - sty_new):
    out.append("   .%s   (旧版模板是否用: %s)" % (c, c in head_used))

out.append("")
out.append("=== 新版有、旧版没有的 class ===")
for c in sorted(sty_new - head_sty):
    out.append("   .%s" % c)

mine = io.open(".oc_cls2.txt", "w", encoding="utf-8")
mine.write("\n".join(out) + "\n")
mine.close()
print("written")