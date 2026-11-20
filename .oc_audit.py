# -*- coding: utf-8 -*-
import io, re, sys

p = r"budget/src/pages/orgChart/views/Home.vue"
s = io.open(p, encoding="utf-8").read()

i = s.index("<style")
tpl = s[:i]
sty = s[i:]

# 1) 模板里用到但样式里没定义的 class
used = set()
for m in re.finditer(r'class="([^"]+)"', tpl):
    for c in m.group(1).split():
        used.add(c)
for m in re.finditer(r":class=\"([^\"]+)\"", tpl):
    for c in re.findall(r"'([\w-]+)'", m.group(1)):
        if ":" not in c:
            used.add(c)
used = {c for c in used if c and not c.startswith("el-") and "{" not in c}
defined = set(re.findall(r"\.([A-Za-z][\w-]*)", sty))
print("== 模板用了但样式没定义 ==")
for c in sorted(used - defined):
    print("   ." + c)

# 2) 样式定义了但模板没用（可能是残留）
print("\n== 样式定义了但模板没用 ==")
for c in sorted(defined - used):
    if c not in ("oc-app-shell",):
        print("   ." + c)

# 3) 检查 template / script / style 标签配对
print("\n== 标签 ==")
print("   <template> x%d  </template> x%d" % (s.count("<template>"), s.count("</template>")))
print("   <script> x%d  </script> x%d" % (s.count("<script>"), s.count("</script>")))
print("   <style x%d  </style> x%d" % (s.count("<style"), s.count("</style>")))
print("   文件行数:", s.count("\n") + 1)
print("   末尾:", repr(s[-30:]))