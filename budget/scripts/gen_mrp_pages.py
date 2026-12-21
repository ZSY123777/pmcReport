# -*- coding: utf-8 -*-
import os

ROOT = os.path.join(os.path.dirname(__file__), "..", "src", "pages")


def w(path, text):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write(text)


INPUT_QUERIES = [
    ("pvaMrpPlanInput", "plan", "计划输入", "MRP 投产计划表（mrp_production_plan）只读查询"),
    ("pvaMrpStockOpo", "stock_opo", "库存与在途", "库存与在途合并表（mrp_stock_opo）只读查询"),
    ("pvaMrpRouting", "routing", "制程参数", "制程链路、周期与良率（mrp_routing）只读查询"),
]

QUERIES = [
    ("pvaMrpResult", "result", "运算结果与缺口", "按批次查看物料周度缺口与建议（默认仅缺口）", True),
    ("pvaMrpDemand", "demand", "需求明细", "BOM 展开后的独立/相关需求", False),
    ("pvaMrpSupply", "supply", "供给明细", "库存快照与在途 OPO", False),
    ("pvaMrpNetting", "netting", "净需求扣减", "逐周滚动扣减过程", False),
    ("pvaMrpException", "exception", "例外信息", "缺 BOM、需求逾期等", False),
    ("pvaMrpPurchase", "purchase", "采购建议", "外购件缺口建议下单", False),
    ("pvaMrpProduction", "production", "生产建议", "自制件缺口建议投产", False),
]

RUN_HOME_VUE = r"""<template>
  <div class="mp-page">
    <div class="mp-shell">
      <header class="mp-header">
        <div>
          <h1 class="mp-title">MRP 运算触发</h1>
          <p class="mp-sub">在此手动触发运算批次；下方链接打开各查询页（按批次只读）。</p>
        </div>
        <el-tag :type="backendOk ? 'success' : 'danger'" effect="plain">{{ backendOk ? '已连接' : '未连接' }}</el-tag>
      </header>
      <el-alert v-if="lastError" type="error" :title="lastError" show-icon closable @close="lastError = ''" />
      <el-alert v-if="lastSuccess" type="success" :title="lastSuccess" show-icon closable @close="lastSuccess = ''" />
      <section class="mrp-card">
        <el-form label-width="100px">
          <el-form-item label="运算版本">
            <el-select v-model="form.calcVersion" style="width:300px">
              <el-option v-for="v in calcVersions" :key="v" :label="v" :value="v" />
            </el-select>
          </el-form-item>
          <el-form-item label="快照日"><el-date-picker v-model="form.snapshotDate" type="date" value-format="YYYY-MM-DD" /></el-form-item>
          <el-form-item label="计划起"><el-date-picker v-model="form.scopeStart" type="date" value-format="YYYY-MM-DD" /></el-form-item>
          <el-form-item label="计划止"><el-date-picker v-model="form.scopeEnd" type="date" value-format="YYYY-MM-DD" /></el-form-item>
          <el-form-item>
            <el-button type="primary" size="large" :loading="running" @click="onRun">执行 MRP 运算</el-button>
            <el-button @click="reloadRuns">刷新批次</el-button>
          </el-form-item>
        </el-form>
      </section>
      <section class="mrp-card mrp-links">
        <a href="/pvaMrpResult/" target="_blank">运算结果</a>
        <a href="/pvaMrpDemand/" target="_blank">需求</a>
        <a href="/pvaMrpSupply/" target="_blank">供给</a>
        <a href="/pvaMrpNetting/" target="_blank">净需求</a>
        <a href="/pvaMrpException/" target="_blank">例外</a>
        <a href="/pvaMrpPurchase/" target="_blank">采购建议</a>
        <a href="/pvaMrpProduction/" target="_blank">生产建议</a>
      </section>
      <el-table :data="runs" border size="small" v-loading="runsLoading">
        <el-table-column prop="run_no" label="批次" width="140" />
        <el-table-column prop="calc_version" label="版本" width="130" />
        <el-table-column prop="status" label="状态" width="80" />
        <el-table-column prop="finished_at" label="完成时间" />
      </el-table>
    </div>
  </div>
</template>
<script>
import { fetchMrpMeta, fetchMrpRuns, runMrp, readMrpError } from '../../pvaMrpShared/mrpApi'
function monday() { const d = new Date(); const w = d.getDay()||7; d.setDate(d.getDate()-w+1); return d.toISOString().slice(0,10) }
export default {
  data() {
    const s = monday()
    const e = new Date(s); e.setMonth(e.getMonth()+12)
    return { backendOk:false, lastError:'', lastSuccess:'', calcVersions:[], form:{ calcVersion:'6+6 组合执行版', snapshotDate:'', scopeStart:s, scopeEnd:e.toISOString().slice(0,10) }, running:false, runs:[], runsLoading:false }
  },
  async mounted() {
    const y = new Date(); y.setDate(y.getDate()-1); this.form.snapshotDate = y.toISOString().slice(0,10)
    try { const m = await fetchMrpMeta(); this.backendOk=true; this.calcVersions=m.calcVersions||[]; if(m.defaultCalcVersion) this.form.calcVersion=m.defaultCalcVersion } catch(e){ this.lastError=readMrpError(e) }
    await this.reloadRuns()
  },
  methods: {
    async reloadRuns() { this.runsLoading=true; try{ this.runs=(await fetchMrpRuns(1,30)).rows||[] } catch(e){ this.lastError=readMrpError(e) } finally{ this.runsLoading=false } },
    async onRun() {
      this.running=true; this.lastError=''; this.lastSuccess=''
      try {
        const out = await runMrp({ calcVersion:this.form.calcVersion, snapshotDate:this.form.snapshotDate, scopeStart:this.form.scopeStart, scopeEnd:this.form.scopeEnd, runType:'全量' })
        this.lastSuccess = '完成 ' + (out.runNo||'')
        await this.reloadRuns()
      } catch(e){ this.lastError=readMrpError(e) } finally { this.running=false }
    }
  }
}
</script>
<style scoped>
.mp-page{padding:20px;background:#f5f7fa;min-height:100vh}.mp-title{font-size:22px;font-weight:600}.mp-sub{font-size:13px;color:#666;margin-top:6px}.mrp-card{background:#fff;padding:16px;margin:12px 0;border-radius:8px}.mrp-links{display:flex;flex-wrap:wrap;gap:12px}.mrp-links a{color:#409eff}
</style>
"""


def main():
    for page, view, title, sub in INPUT_QUERIES:
        base = os.path.join(ROOT, page)
        w(
            os.path.join(base, "App.vue"),
            "<template>\n  <router-view />\n</template>\n"
            "<script>\nexport default { name: '%sApp' }\n</script>\n" % page,
        )
        w(
            os.path.join(base, "main.js"),
            "import App from './App.vue'\n"
            "import router from './router'\n"
            "import { bootMrpApp } from '../pvaMrpShared/pageBoot'\n"
            "bootMrpApp(App, router)\n",
        )
        w(
            os.path.join(base, "router", "index.js"),
            "import { createRouter, createWebHistory } from 'vue-router'\n"
            "import Home from '../views/Home.vue'\n"
            "export default createRouter({\n"
            "  history: createWebHistory('/%s/'),\n"
            "  routes: [{ path: '/', name: 'home', component: Home }]\n"
            "})\n" % page,
        )
        w(
            os.path.join(base, "views", "Home.vue"),
            "<template>\n"
            '  <MrpInputQueryHome view="%s" title="%s" subtitle="%s" />\n'
            "</template>\n"
            "<script>\n"
            "import MrpInputQueryHome from '../../pvaMrpShared/MrpInputQueryHome.vue'\n"
            "export default { name: '%sHome', components: { MrpInputQueryHome } }\n"
            "</script>\n" % (view, title, sub, page),
        )

    for page, view, title, sub, gap in QUERIES:
        base = os.path.join(ROOT, page)
        gap_prop = ':gap-only-default="true"' if gap else ""
        w(
            os.path.join(base, "App.vue"),
            "<template>\n  <router-view />\n</template>\n"
            "<script>\nexport default { name: '%sApp' }\n</script>\n" % page,
        )
        w(
            os.path.join(base, "main.js"),
            "import App from './App.vue'\n"
            "import router from './router'\n"
            "import { bootMrpApp } from '../pvaMrpShared/pageBoot'\n"
            "bootMrpApp(App, router)\n",
        )
        w(
            os.path.join(base, "router", "index.js"),
            "import { createRouter, createWebHistory } from 'vue-router'\n"
            "import Home from '../views/Home.vue'\n"
            "export default createRouter({\n"
            "  history: createWebHistory('/%s/'),\n"
            "  routes: [{ path: '/', name: 'home', component: Home }]\n"
            "})\n" % page,
        )
        w(
            os.path.join(base, "views", "Home.vue"),
            "<template>\n"
            '  <MrpQueryHome view="%s" title="%s" subtitle="%s" %s />\n'
            "</template>\n"
            "<script>\n"
            "import MrpQueryHome from '../../pvaMrpShared/MrpQueryHome.vue'\n"
            "export default { name: '%sHome', components: { MrpQueryHome } }\n"
            "</script>\n" % (view, title, sub, gap_prop, page),
        )

    run_base = os.path.join(ROOT, "pvaMrpRun")
    w(
        os.path.join(run_base, "App.vue"),
        "<template>\n  <router-view />\n</template>\n"
        "<script>\nexport default { name: 'PvaMrpRunApp' }\n</script>\n",
    )
    w(
        os.path.join(run_base, "main.js"),
        "import App from './App.vue'\n"
        "import router from './router'\n"
        "import { bootMrpApp } from '../pvaMrpShared/pageBoot'\n"
        "bootMrpApp(App, router)\n",
    )
    w(
        os.path.join(run_base, "router", "index.js"),
        "import { createRouter, createWebHistory } from 'vue-router'\n"
        "import Home from '../views/Home.vue'\n"
        "export default createRouter({\n"
        "  history: createWebHistory('/pvaMrpRun/'),\n"
        "  routes: [{ path: '/', name: 'home', component: Home }]\n"
        "})\n",
    )
    w(os.path.join(run_base, "views", "Home.vue"), RUN_HOME_VUE)
    print("generated", len(INPUT_QUERIES) + len(QUERIES) + 1, "pages under", ROOT)


if __name__ == "__main__":
    main()