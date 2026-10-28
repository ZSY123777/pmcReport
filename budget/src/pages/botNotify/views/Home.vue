<template>
  <FileVaultAuthShell
    class="bn-paper-theme"
    v-model:authenticated="authenticated"
    v-model:username="authUsername"
    v-model:is-manager="authIsManager"
    title="机器人配置"
    login-title="机器人配置登录"
    :show-permission="false"
    :show-audit="false"
    :show-page-admin-grant="false"
    @ready="onAuthReady"
  >
    <div class="bn-root">
      <div v-if="!authenticated" class="bn-placeholder" />
      <template v-else>
        <header class="bn-topbar">
          <div class="bn-topbar-left">
            <h2 class="bn-title">飞书机器人配置</h2>
            <span class="bn-subtitle">机器人 · Agent推送 · 推送群 · 外发泰国私信 · 推送记录 · 人员库</span>
          </div>
          <div class="bn-topbar-right">
            <el-button :loading="loading" @click="load">刷新</el-button>
          </div>
        </header>

        <div v-if="!authIsManager" class="bn-forbidden">仅超级管理员可配置</div>

        <div v-else v-loading="loading" class="bn-layout">
          <div class="bn-tabs">
            <button
              type="button"
              class="bn-tab"
              :class="{ active: mainTab === 'bots' }"
              @click="mainTab = 'bots'"
            >
              机器人
            </button>
            <button
              type="button"
              class="bn-tab"
              :class="{ active: mainTab === 'agentPush' }"
              @click="mainTab = 'agentPush'"
            >
              Agent推送
            </button>
            <button
              type="button"
              class="bn-tab"
              :class="{ active: mainTab === 'chats' }"
              @click="mainTab = 'chats'"
            >
              推送群库
            </button>
            <button
              type="button"
              class="bn-tab"
              :class="{ active: mainTab === 'dm' }"
              @click="mainTab = 'dm'"
            >
              外发泰国私信
            </button>
            <button
              type="button"
              class="bn-tab"
              :class="{ active: mainTab === 'records' }"
              @click="openRecordsTab"
            >
              推送记录
            </button>
            <button
              type="button"
              class="bn-tab"
              :class="{ active: mainTab === 'persons' }"
              @click="mainTab = 'persons'"
            >
              人员库
            </button>
          </div>

          <!-- 机器人 -->
          <div v-show="mainTab === 'bots'" class="bn-pane">
            <aside class="bn-bot-aside">
              <button type="button" class="bn-add-btn" @click="openCreateBot">＋ 新增机器人</button>
              <button
                v-for="b in bots"
                :key="b.id"
                type="button"
                class="bn-bot-card"
                :class="{ active: activeBotId === b.id }"
                @click="selectBot(b.id)"
              >
                <div class="bn-bot-card-title">{{ b.name }}</div>
                <div class="bn-bot-card-purpose">{{ b.purpose || '—' }}</div>
                <div class="bn-bot-card-meta">
                  <el-tag size="small" :type="b.enabled ? 'success' : 'info'">
                    {{ b.enabled ? '已开启' : '已关闭' }}
                  </el-tag>
                  <el-tag v-if="b.featureCode" size="small" type="warning">
                    {{ featureLabel(b.featureCode) }}
                  </el-tag>
                </div>
              </button>
            </aside>

            <main v-if="currentBot" class="bn-main">
              <div class="bn-card">
                <div class="bn-card-head">
                  <div class="bn-card-title">基础信息</div>
                  <div class="bn-card-actions">
                    <el-button type="danger" plain :loading="deleting" @click="removeBot">删除</el-button>
                    <el-button type="primary" :loading="saving" @click="saveCurrentBot">保存</el-button>
                  </div>
                </div>
                <div class="bn-form">
                  <div class="bn-form-row">
                    <div class="bn-form-label"><div class="bn-label">名称</div></div>
                    <div class="bn-form-control"><el-input v-model="form.name" maxlength="64" /></div>
                  </div>
                  <div class="bn-form-row">
                    <div class="bn-form-label">
                      <div class="bn-label">标识 botKey</div>
                      <div class="bn-help">唯一英文标识，如 app / pmc</div>
                    </div>
                    <div class="bn-form-control"><el-input v-model="form.botKey" maxlength="64" /></div>
                  </div>
                  <div class="bn-form-row">
                    <div class="bn-form-label"><div class="bn-label">用途说明</div></div>
                    <div class="bn-form-control"><el-input v-model="form.purpose" maxlength="200" /></div>
                  </div>
                  <div class="bn-form-row">
                    <div class="bn-form-label"><div class="bn-label">App ID</div></div>
                    <div class="bn-form-control"><el-input v-model="form.appId" /></div>
                  </div>
                  <div class="bn-form-row">
                    <div class="bn-form-label">
                      <div class="bn-label">App Secret</div>
                      <div class="bn-help">留空则保持原密钥不变（当前 {{ form.appSecretMasked || '未设置' }}）</div>
                    </div>
                    <div class="bn-form-control">
                      <el-input v-model="form.appSecret" type="password" show-password placeholder="不修改请留空" />
                    </div>
                  </div>
                  <div class="bn-form-row">
                    <div class="bn-form-label">
                      <div class="bn-label">业务用途</div>
                      <div class="bn-help">系统按用途自动选用对应机器人发消息</div>
                    </div>
                    <div class="bn-form-control">
                      <el-select v-model="form.featureCode" clearable placeholder="无（自定义）" style="width: 280px">
                        <el-option
                          v-for="f in featureOptions"
                          :key="f.code || '_'"
                          :label="f.label"
                          :value="f.code"
                        />
                      </el-select>
                    </div>
                  </div>
                  <div class="bn-form-row">
                    <div class="bn-form-label"><div class="bn-label">推送开关</div></div>
                    <div class="bn-form-control">
                      <el-switch v-model="form.enabled" active-text="开启" inactive-text="关闭" />
                    </div>
                  </div>
                  <div v-if="showTemplates" class="bn-form-row">
                    <div class="bn-form-label">
                      <div class="bn-label">推送内容</div>
                      <div class="bn-help">仅群推送；外发泰国私信请到「外发泰国私信」单独配置</div>
                    </div>
                    <div class="bn-form-control">
                      <el-checkbox-group v-model="form.pushChannels" class="bn-channel-grid">
                        <el-checkbox label="text" border>推送文字消息（群）</el-checkbox>
                        <el-checkbox label="image" border>推送物料表图片（群）</el-checkbox>
                      </el-checkbox-group>
                    </div>
                  </div>
                  <div class="bn-form-row">
                    <div class="bn-form-label">
                      <div class="bn-label">推送群</div>
                      <div class="bn-help">从群库勾选；未在库中的可先到「推送群库」新增</div>
                    </div>
                    <div class="bn-form-control">
                      <el-checkbox-group v-model="form.selectedChatIds" class="bn-chat-grid">
                        <el-checkbox
                          v-for="c in chatPool"
                          :key="c.chatId"
                          :label="c.chatId"
                          border
                          class="bn-chat-check"
                        >
                          <span class="bn-chat-name">{{ c.name || '未命名群' }}</span>
                          <span class="bn-chat-id">{{ c.chatId }}</span>
                        </el-checkbox>
                      </el-checkbox-group>
                      <p v-if="!chatPool.length" class="bn-empty">群库为空，请先到「推送群库」添加</p>
                    </div>
                  </div>
                  <div class="bn-form-row">
                    <div class="bn-form-label">
                      <div class="bn-label">群连通性测试</div>
                      <div class="bn-help">只发到已勾选推送群，不发私信</div>
                    </div>
                    <div class="bn-form-control">
                      <el-button
                        type="warning"
                        :loading="testing"
                        :disabled="!form.selectedChatIds.length"
                        @click="sendTest"
                      >
                        发送群测试
                      </el-button>
                    </div>
                  </div>
                </div>
              </div>

              <div v-if="showTemplates" class="bn-card bn-tpl-card">
                <div class="bn-card-title">消息模板（外发单据提醒）</div>
                <div class="bn-tpl-layout">
                  <aside class="bn-event-list">
                    <button
                      v-for="ev in events"
                      :key="ev.key"
                      type="button"
                      class="bn-event-item"
                      :class="{ active: activeEvent === ev.key }"
                      @click="activeEvent = ev.key"
                    >
                      <span class="bn-event-title">{{ ev.title }}</span>
                      <span class="bn-event-desc">{{ ev.desc }}</span>
                    </button>
                  </aside>
                  <div class="bn-tpl-work">
                    <div class="bn-tpl-toolbar">
                      <span class="bn-tpl-current">{{ activeEventMeta?.title || '文案' }}</span>
                      <el-button size="small" @click="resetTemplate">恢复默认</el-button>
                    </div>
                    <div class="bn-ph-bar">
                      <span class="bn-ph-label">插入占位符</span>
                      <button
                        v-for="ph in displayPlaceholders"
                        :key="ph.key"
                        type="button"
                        class="bn-ph-chip"
                        :class="{ 'bn-ph-at': String(ph.key || '').startsWith('@') }"
                        :title="ph.desc"
                        @click="insertToken(ph.token)"
                      >
                        {{ ph.token }}
                      </button>
                    </div>
                    <div class="bn-editor-grid">
                      <div class="bn-editor-col">
                        <div class="bn-col-label">模板正文</div>
                        <el-input
                          v-model="form.templates[activeEvent]"
                          type="textarea"
                          :rows="12"
                          resize="none"
                          class="bn-textarea"
                          @focus="onTplFocus"
                        />
                      </div>
                      <div class="bn-editor-col">
                        <div class="bn-col-label">效果预览</div>
                        <pre class="bn-preview">{{ previewText }}</pre>
                      </div>
                    </div>
                  </div>
                </div>
              </div>
            </main>
            <div v-else class="bn-empty-main">请选择或新增机器人</div>
          </div>

          <!-- Agent 导出文件推送（独立于外发泰国） -->
          <div v-show="mainTab === 'agentPush'" class="bn-pane bn-pane-chats">
            <div class="bn-card" style="width: 100%">
              <div class="bn-card-head">
                <div>
                  <div class="bn-card-title" style="padding: 0; border: none; background: transparent">
                    Agent 导出推送
                  </div>
                  <div class="bn-help" style="margin-top: 4px">
                    {{ agentPush.hint || 'Agent 导出成功后是否把文件推到飞书群；与外发泰国单据提醒完全独立。' }}
                  </div>
                </div>
                <el-button type="primary" :loading="agentPushSaving" @click="saveAgentPush">保存</el-button>
              </div>
              <div v-if="!agentPush.configBotId" class="bn-empty" style="padding: 16px">
                尚未绑定「Agent 导出推文件」用途的机器人。请先到「机器人」页，给某个机器人选用途
                <b>Agent 导出推文件</b>（配置落库用），本页再选实际发消息的凭证机器人（推荐 PMC）。
              </div>
              <div v-else class="bn-form">
                <div class="bn-form-row">
                  <div class="bn-form-label">
                    <div class="bn-label">是否推送</div>
                    <div class="bn-help">关闭后 Agent 成功也不发群文件</div>
                  </div>
                  <div class="bn-form-control">
                    <el-switch v-model="agentPush.enabled" active-text="开启" inactive-text="关闭" />
                  </div>
                </div>
                <div class="bn-form-row">
                  <div class="bn-form-label">
                    <div class="bn-label">推送机器人（凭证）</div>
                    <div class="bn-help">用哪套 App ID/Secret 发文件；默认 PMC，与外发泰国开关无关</div>
                  </div>
                  <div class="bn-form-control">
                    <el-select v-model="agentPush.senderBotKey" style="width: 320px" placeholder="选择机器人">
                      <el-option
                        v-for="b in agentPush.botOptions"
                        :key="b.botKey"
                        :label="agentBotOptionLabel(b)"
                        :value="b.botKey"
                      />
                    </el-select>
                    <p class="bn-help" style="margin-top: 6px">
                      配置载体：{{ agentPush.configBotName || agentPush.configBotKey }}
                      （feature=agent_export）
                    </p>
                  </div>
                </div>
                <div class="bn-form-row">
                  <div class="bn-form-label">
                    <div class="bn-label">推送群</div>
                    <div class="bn-help">勾选后 Agent 文件发到这些群；请确保所选机器人已入群</div>
                  </div>
                  <div class="bn-form-control">
                    <el-checkbox-group v-model="agentPush.selectedChatIds" class="bn-chat-grid">
                      <el-checkbox
                        v-for="c in chatPool"
                        :key="'ap-' + c.chatId"
                        :label="c.chatId"
                        border
                        class="bn-chat-check"
                      >
                        <span class="bn-chat-name">{{ c.name || '未命名群' }}</span>
                        <span class="bn-chat-id">{{ c.chatId }}</span>
                      </el-checkbox>
                    </el-checkbox-group>
                    <p v-if="!chatPool.length" class="bn-empty">群库为空，请先到「推送群库」添加</p>
                  </div>
                </div>
                <div class="bn-form-row">
                  <div class="bn-form-label">
                    <div class="bn-label">群连通性测试</div>
                    <div class="bn-help">用上方所选凭证机器人，只发到已勾选群</div>
                  </div>
                  <div class="bn-form-control">
                    <el-button
                      type="warning"
                      :loading="agentPushTesting"
                      :disabled="!agentPush.selectedChatIds.length || !agentPush.senderBotKey"
                      @click="sendAgentPushTest"
                    >
                      发送群测试
                    </el-button>
                  </div>
                </div>
              </div>
            </div>
          </div>

          <!-- 推送群库 -->
          <div v-show="mainTab === 'chats'" class="bn-pane bn-pane-chats">
            <div class="bn-card" style="width: 100%">
              <div class="bn-card-head">
                <div class="bn-card-title">推送群库</div>
                <el-button type="primary" @click="openCreateChat">＋ 新增推送群</el-button>
              </div>
              <el-table :data="chatPool" size="small" border stripe class="bn-table">
                <el-table-column prop="name" label="群名称" min-width="160" />
                <el-table-column prop="chatId" label="chat_id" min-width="240" />
                <el-table-column prop="remark" label="备注" min-width="120" />
                <el-table-column label="操作" width="220" fixed="right">
                  <template #default="{ row }">
                    <el-button link type="primary" size="small" @click="openEditChat(row)">编辑</el-button>
                    <el-button
                      link
                      type="warning"
                      size="small"
                      :loading="refreshingId === row.id"
                      @click="doRefreshName(row)"
                    >
                      拉群名
                    </el-button>
                    <el-button link type="danger" size="small" @click="removeChat(row)">删除</el-button>
                  </template>
                </el-table-column>
              </el-table>
            </div>
          </div>

          <!-- 私信推送（独立模块） -->
          <div v-show="mainTab === 'dm'" class="bn-pane bn-pane-chats">
            <div v-if="!dmForm.botId" class="bn-card" style="width: 100%">
              <p class="bn-empty" style="padding: 24px 16px">
                尚未配置「外发泰国单据提醒」机器人。请先在「机器人」页新增并绑定用途后再配私信。
              </p>
            </div>
            <template v-else>
              <div class="bn-card" style="width: 100%">
                <div class="bn-card-head">
                  <div>
                    <div class="bn-card-title" style="padding: 0; border: none; background: transparent">
                      外发泰国私信
                    </div>
                    <div class="bn-help" style="margin-top: 4px">
                      只控制外发泰国单据的飞书私信，和群消息、Agent 推送分开。每一类单独开关，关闭的类不会发出。
                      发信应用：<b>{{ dmSenderLabel }}</b>。人员库须有飞书 open_id。
                    </div>
                  </div>
                  <el-button type="primary" :loading="dmSaving" @click="saveDmConfig">保存外发私信</el-button>
                </div>
                <div class="bn-form">
                  <div class="bn-form-row">
                    <div class="bn-form-label">
                      <div class="bn-label">发给创建人</div>
                      <div class="bn-help">每一类单独开关，只影响单据创建人</div>
                    </div>
                    <div class="bn-form-control">
                      <div class="bn-dm-switch-list">
                        <div v-for="ev in dmEventMeta" :key="'dm-c-' + ev.key" class="bn-dm-switch-row">
                          <div class="bn-dm-switch-copy">
                            <div class="bn-dm-switch-title">{{ ev.title }}</div>
                            <div class="bn-help">{{ ev.detail }}</div>
                          </div>
                          <el-switch
                            :model-value="isDmEventOn(ev.key)"
                            active-text="开"
                            inactive-text="关"
                            @change="(on) => setDmEvent(ev.key, on)"
                          />
                        </div>
                        <p v-if="!dmEventMeta.length" class="bn-empty">暂无分类</p>
                      </div>
                    </div>
                  </div>
                  <div class="bn-form-row">
                    <div class="bn-form-label">
                      <div class="bn-label">发给物料管理员</div>
                      <div class="bn-help">每一类单独开关，只影响物料管理员；与创建人互不影响</div>
                    </div>
                    <div class="bn-form-control">
                      <div class="bn-dm-switch-list">
                        <div v-for="ev in dmEventMeta" :key="'dm-b-' + ev.key" class="bn-dm-switch-row">
                          <div class="bn-dm-switch-copy">
                            <div class="bn-dm-switch-title">{{ ev.title }}</div>
                            <div class="bn-help">{{ ev.detail }}</div>
                          </div>
                          <el-switch
                            :model-value="isDmAdminEventOn(ev.key)"
                            active-text="开"
                            inactive-text="关"
                            @change="(on) => setDmAdminEvent(ev.key, on)"
                          />
                        </div>
                        <p v-if="!dmEventMeta.length" class="bn-empty">暂无分类</p>
                      </div>
                    </div>
                  </div>
                  <div class="bn-form-row">
                    <div class="bn-form-label">
                      <div class="bn-label">私信收件人</div>
                      <div class="bn-help">固定规则，无需手工勾选</div>
                    </div>
                    <div class="bn-form-control">
                      <div class="bn-dm-auto-box">
                        <p class="bn-dm-auto-title">自动推送给：</p>
                        <ul class="bn-dm-auto-list">
                          <li>单据<strong>创建人</strong>（按单号取 created_by）</li>
                          <li>全部<strong>物料管理员</strong>（out_th_page_admin.role=material_admin）</li>
                        </ul>
                        <p class="bn-help" style="margin-top: 8px">
                          上面每一类开关单独生效。人员库须填好飞书 open_id。发信应用：
                          <b>{{ dmSenderLabel }}</b>
                        </p>
                        <div v-if="materialAdmins.length" class="bn-dm-admin-list">
                          <div class="bn-help" style="margin-bottom: 6px">
                            当前物料管理员（{{ materialAdmins.length }}）
                          </div>
                          <el-tag
                            v-for="a in materialAdmins"
                            :key="'ma-' + a.username"
                            size="small"
                            :type="a.hasOpenId ? 'success' : 'warning'"
                            effect="plain"
                            style="margin: 0 6px 6px 0"
                          >
                            {{ a.username }}{{ a.hasOpenId ? '' : '（缺 open_id）' }}
                          </el-tag>
                        </div>
                        <p v-else class="bn-empty" style="margin-top: 8px">暂无物料管理员角色账号</p>
                      </div>
                    </div>
                  </div>
                  <div class="bn-form-row">
                    <div class="bn-form-label">
                      <div class="bn-label">私信测试</div>
                      <div class="bn-help">不发群。扩展录入、表单备注、新建单据图片没有群文案，测试直接发示例私信。</div>
                    </div>
                    <div class="bn-form-control">
                      <div class="bn-dm-actions" style="margin-top: 0">
                        <el-select v-model="dmTestEvent" style="width: 180px" placeholder="测试事项">
                          <el-option
                            v-for="ev in dmEventMeta"
                            :key="'dm-test-' + ev.key"
                            :label="ev.title"
                            :value="ev.key"
                          />
                        </el-select>
                        <el-button size="small" @click="dmTestPersonIds = personsWithOpenId.map((p) => normalizePersonId(p.id))">全选有 open_id</el-button>
                        <el-button size="small" @click="dmTestPersonIds = []">清空</el-button>
                        <el-button
                          type="primary"
                          :loading="dmTesting"
                          :disabled="!dmTestPersonIds.length"
                          @click="sendDmTest"
                        >
                          发送私信测试（{{ dmTestPersonIds.length }}人）
                        </el-button>
                      </div>
                      <el-select
                        v-model="dmTestPersonIds"
                        multiple
                        filterable
                        collapse-tags
                        collapse-tags-tooltip
                        :max-collapse-tags="4"
                        placeholder="多选测试收件人"
                        style="width: 100%; margin-top: 10px"
                      >
                        <el-option
                          v-for="p in personPool"
                          :key="'dm-test-opt-' + p.id"
                          :label="personOptionLabel(p)"
                          :value="normalizePersonId(p.id)"
                          :disabled="!String(p.openId || '').trim()"
                        />
                      </el-select>
                    </div>
                  </div>
                </div>
              </div>
            </template>
          </div>

          <!-- 推送记录：私信 / 群通知 Outbox 审计 -->
          <div v-show="mainTab === 'records'" class="bn-pane bn-pane-chats">
            <div class="bn-card" style="width: 100%">
              <div class="bn-card-head">
                <div>
                  <div class="bn-card-title" style="padding: 0; border: none; background: transparent">
                    推送记录
                  </div>
                  <div class="bn-help" style="margin-top: 4px">
                    外发泰国单据的群文本 / 群图片 / 私信文本 / 私信图片，以及测试发送，均落库可查。
                  </div>
                </div>
                <el-button :loading="recordsLoading" @click="loadRecords()">刷新</el-button>
              </div>
              <div class="bn-records-filters">
                <el-select v-model="recordsQuery.channel" clearable placeholder="通道" style="width: 140px">
                  <el-option label="群文本" value="group_text" />
                  <el-option label="群图片" value="image" />
                  <el-option label="私信文本" value="dm" />
                  <el-option label="创建人私信" value="dm_creator" />
                  <el-option label="私信图片" value="dm_image" />
                </el-select>
                <el-select v-model="recordsQuery.status" clearable placeholder="状态" style="width: 120px">
                  <el-option label="待发送" value="pending" />
                  <el-option label="发送中" value="sending" />
                  <el-option label="成功" value="sent" />
                  <el-option label="失败" value="failed" />
                </el-select>
                <el-input
                  v-model="recordsQuery.formNo"
                  clearable
                  placeholder="单号"
                  style="width: 160px"
                  @keyup.enter="loadRecords(1)"
                />
                <el-button type="primary" :loading="recordsLoading" @click="loadRecords(1)">查询</el-button>
              </div>
              <el-table
                v-loading="recordsLoading"
                :data="recordsList"
                size="small"
                border
                stripe
                class="bn-table"
              >
                <el-table-column prop="id" label="ID" width="70" />
                <el-table-column prop="createdAt" label="入队时间" width="160" />
                <el-table-column prop="channelLabel" label="通道" width="90" />
                <el-table-column prop="eventKey" label="事项" width="90" />
                <el-table-column prop="formNo" label="单号" min-width="110" show-overflow-tooltip />
                <el-table-column prop="recipients" label="收件人" min-width="140" show-overflow-tooltip />
                <el-table-column prop="status" label="状态" width="80">
                  <template #default="{ row }">
                    <el-tag size="small" :type="recordStatusType(row.status)">
                      {{ recordStatusLabel(row.status) }}
                    </el-tag>
                  </template>
                </el-table-column>
                <el-table-column prop="resultDetail" label="结果" min-width="160" show-overflow-tooltip>
                  <template #default="{ row }">
                    {{ row.resultDetail || row.lastError || '—' }}
                  </template>
                </el-table-column>
                <el-table-column prop="sentAt" label="发送时间" width="160" />
                <el-table-column label="内容" width="80" fixed="right">
                  <template #default="{ row }">
                    <el-button link type="primary" size="small" @click="openRecordPayload(row)">查看</el-button>
                  </template>
                </el-table-column>
              </el-table>
              <div class="bn-records-pager">
                <el-pagination
                  background
                  layout="total, prev, pager, next"
                  :total="recordsTotal"
                  :page-size="recordsQuery.size"
                  :current-page="recordsQuery.page"
                  @current-change="loadRecords"
                />
              </div>
            </div>
          </div>

          <!-- 人员库（独立） -->
          <div v-show="mainTab === 'persons'" class="bn-pane bn-pane-chats">
            <div class="bn-card" style="width: 100%">
              <div class="bn-card-head">
                <div>
                  <div class="bn-card-title" style="padding: 0; border: none; background: transparent">
                    人员库
                  </div>
                  <div class="bn-help" style="margin-top: 4px">
                    数据来自文件库用户；open_id 对应 file_vault_user.userid（ou_ 开头）。外发泰国私信按类开关，在「外发泰国私信」里配置。
                  </div>
                </div>
              </div>
              <el-table :data="personPool" size="small" border stripe class="bn-table">
                <el-table-column prop="name" label="姓名" min-width="120" />
                <el-table-column prop="openId" label="open_id" min-width="280">
                  <template #default="{ row }">
                    <span :class="{ 'bn-empty-id': !row.openId }">{{ row.openId || '未配置' }}</span>
                  </template>
                </el-table-column>
                <el-table-column prop="remark" label="备注" min-width="120" />
                <el-table-column label="状态" width="90">
                  <template #default="{ row }">
                    <el-tag size="small" :type="row.enabled ? 'success' : 'info'">
                      {{ row.enabled ? '启用' : '禁用' }}
                    </el-tag>
                  </template>
                </el-table-column>
                <el-table-column label="操作" width="100" fixed="right">
                  <template #default="{ row }">
                    <el-button link type="primary" size="small" @click="openEditPerson(row)">
                      编辑 open_id
                    </el-button>
                  </template>
                </el-table-column>
              </el-table>
            </div>
          </div>
        </div>
      </template>
    </div>

    <el-dialog v-model="botDialog" title="新增机器人" width="520px" destroy-on-close>
      <el-form label-width="100px">
        <el-form-item label="名称" required>
          <el-input v-model="newBot.name" />
        </el-form-item>
        <el-form-item label="标识" required>
          <el-input v-model="newBot.botKey" placeholder="如 custom1" />
        </el-form-item>
        <el-form-item label="App ID" required>
          <el-input v-model="newBot.appId" />
        </el-form-item>
        <el-form-item label="App Secret" required>
          <el-input v-model="newBot.appSecret" type="password" show-password />
        </el-form-item>
        <el-form-item label="用途说明">
          <el-input v-model="newBot.purpose" />
        </el-form-item>
        <el-form-item label="业务用途">
          <el-select v-model="newBot.featureCode" clearable placeholder="无" style="width: 100%">
            <el-option
              v-for="f in featureOptions"
              :key="f.code || '_'"
              :label="f.label"
              :value="f.code"
            />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="botDialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitCreateBot">创建</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="chatDialog" :title="chatEditId ? '编辑推送群' : '新增推送群'" width="480px" destroy-on-close>
      <el-form label-width="90px">
        <el-form-item label="chat_id" required>
          <el-input v-model="chatForm.chatId" placeholder="oc_xxxxxxxx" />
        </el-form-item>
        <el-form-item label="群名称">
          <el-input v-model="chatForm.name" placeholder="可稍后「拉群名」自动填充" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="chatForm.remark" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="chatDialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitChat">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="personDialog" title="编辑推送人 open_id" width="480px" destroy-on-close>
      <el-form label-width="90px">
        <el-form-item label="姓名">
          <el-input :model-value="personForm.name" disabled />
        </el-form-item>
        <el-form-item label="open_id">
          <el-input v-model="personForm.openId" placeholder="ou_xxxxxxxx（飞书人员 open_id，可留空清空）" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="personDialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitPerson">保存</el-button>
      </template>
    </el-dialog>
  </FileVaultAuthShell>
</template>

<script setup>
import { computed, nextTick, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { FileVaultAuthShell } from '@fileVaultAuth'
import {
  createBot,
  createChat,
  deleteBot,
  deleteChat,
  fetchBotAdminConfig,
  fetchPushOutbox,
  refreshChatName,
  saveAgentPushConfig,
  testBotNotify,
  testBotDmNotify,
  updateBot,
  updateChat,
  updatePerson
} from '../api'

const authenticated = ref(false)
const authUsername = ref('')
const authIsManager = ref(false)
const loading = ref(false)
const saving = ref(false)
const deleting = ref(false)
const testing = ref(false)
const dmTesting = ref(false)
const dmSaving = ref(false)
const agentPushSaving = ref(false)
const agentPushTesting = ref(false)
const refreshingId = ref(null)

const mainTab = ref('bots')
const bots = ref([])
const chatPool = ref([])
const personPool = ref([])
const featureOptions = ref([])
const events = ref([])
const dmEventMeta = ref([])
const placeholders = ref([])
const dmTestEvent = ref('created')
const dmTestPersonIds = ref([])
const dmSender = ref({ name: '', appId: '', source: '' })
const materialAdmins = ref([])
const activeBotId = ref(null)
const activeEvent = ref('created')

const recordsLoading = ref(false)
const recordsList = ref([])
const recordsTotal = ref(0)
const recordsQuery = reactive({
  channel: '',
  status: '',
  formNo: '',
  page: 1,
  size: 20
})

const agentPush = reactive({
  enabled: false,
  configBotId: null,
  configBotKey: '',
  configBotName: '',
  senderBotKey: 'pmc',
  senderBotName: '',
  selectedChatIds: [],
  botOptions: [],
  hint: ''
})

const botDialog = ref(false)
const chatDialog = ref(false)
const chatEditId = ref(null)
const personDialog = ref(false)
const personEditId = ref(null)
const newBot = reactive({
  name: '',
  botKey: '',
  appId: '',
  appSecret: '',
  purpose: '',
  featureCode: ''
})
const chatForm = reactive({ chatId: '', name: '', remark: '' })
const personForm = reactive({ name: '', openId: '' })

const dmForm = reactive({
  botId: null,
  botName: '',
  enabled: false,
  events: [],
  adminEvents: [],
  personIds: []
})

const form = reactive({
  id: null,
  name: '',
  botKey: '',
  purpose: '',
  appId: '',
  appSecret: '',
  appSecretMasked: '',
  featureCode: '',
  enabled: true,
  selectedChatIds: [],
  pushChannels: ['text', 'image'],
  templates: {}
})

let tplTextarea = null

const DEFAULT_TEMPLATES = {
  created:
    '【{机器人}】外发泰国单据提醒\n时间：{时间}\n【新建单据】\n单据号：{单号} 已创建\n明细行：{行数} 行\n操作人：{操作人}\n打开单据：{链接}',
  status:
    '【{机器人}】外发泰国单据提醒\n时间：{时间}\n【状态变更】\n单据号：{单号}\n状态：{状态前} → {状态后}\n原因：{原因}\n操作人：{操作人}\n打开单据：{链接}',
  split:
    '【{机器人}】外发泰国单据提醒\n时间：{时间}\n【拆单】\n原单：{原单号}\n新单：{新单号}\n原因：{原因}\n操作人：{操作人}\n打开单据：{链接}',
  merge:
    '【{机器人}】外发泰国单据提醒\n时间：{时间}\n【合单】\n来源：{来源单号}\n目标单：{目标单号}\n原因：{原因}\n操作人：{操作人}\n打开单据：{链接}',
  deleted:
    '【{机器人}】外发泰国单据提醒\n时间：{时间}\n【删除单据】\n单据号：{单据列表}\n操作人：{操作人}'
}

const currentBot = computed(() => bots.value.find((b) => b.id === activeBotId.value) || null)
const showTemplates = computed(() => form.featureCode === 'outth_form')
function isDmEventOn(key) {
  return dmForm.events.includes(key)
}

function isDmAdminEventOn(key) {
  return dmForm.adminEvents.includes(key)
}

function setDmEvent(key, on) {
  const next = new Set(dmForm.events)
  if (on) next.add(key)
  else next.delete(key)
  dmForm.events = [...next]
  dmForm.enabled = dmForm.events.length > 0 || dmForm.adminEvents.length > 0
}

function setDmAdminEvent(key, on) {
  const next = new Set(dmForm.adminEvents)
  if (on) next.add(key)
  else next.delete(key)
  dmForm.adminEvents = [...next]
  dmForm.enabled = dmForm.events.length > 0 || dmForm.adminEvents.length > 0
}

const dmSenderLabel = computed(() => {
  const name = String(dmSender.value?.name || '').trim()
  const appId = String(dmSender.value?.appId || '').trim()
  if (name && appId) return `${name}（${appId}）`
  if (appId) return appId
  return '未配置 feishu.dm'
})
const activeEventMeta = computed(() => events.value.find((e) => e.key === activeEvent.value))
const personsWithOpenId = computed(() =>
  (personPool.value || []).filter((p) => p?.id != null && String(p.openId || '').trim())
)
const selectedDmMentions = computed(() => {
  const byId = new Map(personsWithOpenId.value.map((p) => [normalizePersonId(p.id), p]))
  return (dmForm.personIds || [])
    .map((id) => byId.get(normalizePersonId(id)))
    .filter(Boolean)
    .map((p) => ({ name: p.name, openId: p.openId }))
})
const displayPlaceholders = computed(() => {
  const base = Array.isArray(placeholders.value) ? [...placeholders.value] : []
  const keys = new Set(base.map((p) => p.key))
  const ensure = (key, desc) => {
    if (keys.has(key)) return
    keys.add(key)
    base.push({ key, token: `{${key}}`, desc })
  }
  ensure('@所有人', '飞书艾特群内所有人')
  ensure('@操作人', '按私信收件人同名匹配；未匹配则显示姓名')
  for (const m of selectedDmMentions.value) {
    if (m?.name) ensure(`@${m.name.trim()}`, `艾特 ${m.name.trim()}`)
  }
  return base
})
const previewText = computed(() => localPreview(form.templates[activeEvent.value] || ''))

function featureLabel(code) {
  return featureOptions.value.find((f) => f.code === code)?.label || code
}

function localPreview(tpl) {
  const demo = {
    机器人: form.name || '机器人',
    时间: new Date().toISOString().slice(0, 19).replace('T', ' '),
    单号: 'OT-2026-001',
    原单号: 'OT-2026-001',
    新单号: 'OT-2026-001-S1',
    来源单号: 'OT-2026-001、OT-2026-002',
    目标单号: 'OT-2026-010',
    单据列表: 'OT-2026-001',
    状态前: '待办',
    状态后: '已外发',
    原因: '示例原因',
    操作人: '张三',
    行数: '3'
  }
  let text = String(tpl || '')
  text = text.split('{@所有人}').join('@所有人')
  const mentions = selectedDmMentions.value
  const opMention = mentions.find((m) => m?.name && m.name.trim() === demo.操作人)
  text = text.split('{@操作人}').join(opMention ? `@${demo.操作人}` : demo.操作人)
  for (const m of mentions) {
    if (!m?.name) continue
    text = text.split(`{@${m.name.trim()}}`).join(`@${m.name.trim()}`)
  }
  for (const [k, v] of Object.entries(demo)) {
    text = text.split(`{${k}}`).join(v)
  }
  return text.replace(/\{[^}]+\}/g, '') || '（空模板）'
}

function normalizePersonId(id) {
  const n = Number(id)
  return Number.isFinite(n) ? n : id
}

function personOptionLabel(p) {
  const name = String(p?.name || '').trim() || '未命名'
  const oid = String(p?.openId || '').trim()
  return oid ? `${name}（${oid}）` : `${name}（未配置 open_id）`
}

function resolveSelectedPersonIds(atMentions) {
  const list = Array.isArray(atMentions) ? atMentions : []
  const ids = []
  for (const m of list) {
    const name = String(m?.name || '').trim()
    const openId = String(m?.openId || '').trim()
    if (!name || !openId) continue
    const byOpenId = (personPool.value || []).find((p) => String(p.openId || '').trim() === openId)
    const byName = (personPool.value || []).find((p) => String(p.name || '').trim() === name)
    const hit = byOpenId || byName
    if (hit?.id == null) continue
    const nid = normalizePersonId(hit.id)
    if (!ids.includes(nid)) ids.push(nid)
  }
  return ids
}

function groupChannelsOnly(channels) {
  const list = Array.isArray(channels) ? channels : []
  return list.filter((c) => c === 'text' || c === 'image')
}

function applyDmFromBot(bot) {
  if (!bot || bot.featureCode !== 'outth_form') {
    dmForm.botId = null
    dmForm.botName = ''
    dmForm.enabled = false
    dmForm.events = []
    dmForm.adminEvents = []
    dmForm.personIds = []
    return
  }
  dmForm.botId = bot.id
  dmForm.botName = bot.name || ''
  const channels = Array.isArray(bot.pushChannels) ? bot.pushChannels : []
  dmForm.enabled = channels.includes('dm')
  dmForm.events = Array.isArray(bot.dmEvents) ? [...bot.dmEvents] : []
  dmForm.adminEvents = Array.isArray(bot.dmAdminEvents) ? [...bot.dmAdminEvents] : []
  dmForm.enabled = dmForm.events.length > 0 || dmForm.adminEvents.length > 0
  dmForm.personIds = []
  if (!dmTestEvent.value && events.value.length) {
    dmTestEvent.value = events.value[0].key
  }
}

function applyBot(bot) {
  if (!bot) return
  form.id = bot.id
  form.name = bot.name || ''
  form.botKey = bot.botKey || bot.key || ''
  form.purpose = bot.purpose || ''
  form.appId = bot.appId || ''
  form.appSecret = ''
  form.appSecretMasked = bot.appSecretMasked || ''
  form.featureCode = bot.featureCode || ''
  form.enabled = bot.enabled !== false
  form.selectedChatIds = Array.isArray(bot.selectedChatIds) ? [...bot.selectedChatIds] : []
  form.pushChannels = groupChannelsOnly(
    Array.isArray(bot.pushChannels)
      ? bot.pushChannels
      : (bot.featureCode === 'outth_form' ? ['text', 'image'] : [])
  )
  form.templates = { ...DEFAULT_TEMPLATES, ...(bot.templates || {}) }
  if (Array.isArray(bot.placeholders) && bot.placeholders.length) {
    placeholders.value = bot.placeholders
  }
}

function applyView(data, preferBotId) {
  bots.value = Array.isArray(data?.bots) ? data.bots : []
  chatPool.value = Array.isArray(data?.chats) ? data.chats : []
  personPool.value = Array.isArray(data?.persons) ? data.persons : []
  featureOptions.value = Array.isArray(data?.featureOptions) ? data.featureOptions : []
  events.value = Array.isArray(data?.events) ? data.events : []
  dmEventMeta.value = Array.isArray(data?.dmEventMeta) ? data.dmEventMeta : []
  placeholders.value = Array.isArray(data?.placeholders) ? data.placeholders : []
  dmSender.value = data?.dmSender && typeof data.dmSender === 'object'
    ? { name: data.dmSender.name || '', appId: data.dmSender.appId || '', source: data.dmSender.source || '' }
    : { name: '', appId: '', source: '' }
  materialAdmins.value = Array.isArray(data?.materialAdmins) ? data.materialAdmins : []
  applyAgentPush(data?.agentPush)

  const prefer = preferBotId ?? activeBotId.value ?? data?.createdBotId
  if (prefer && bots.value.some((b) => b.id === prefer)) {
    activeBotId.value = prefer
  } else if (!bots.value.some((b) => b.id === activeBotId.value)) {
    activeBotId.value = bots.value[0]?.id ?? null
  }
  applyBot(bots.value.find((b) => b.id === activeBotId.value))
  const outth = bots.value.find((b) => b.featureCode === 'outth_form')
  applyDmFromBot(outth || null)
}

function applyAgentPush(view) {
  const v = view && typeof view === 'object' ? view : {}
  agentPush.enabled = v.enabled === true
  agentPush.configBotId = v.configBotId ?? null
  agentPush.configBotKey = v.configBotKey || ''
  agentPush.configBotName = v.configBotName || ''
  agentPush.senderBotKey = v.senderBotKey || 'pmc'
  agentPush.senderBotName = v.senderBotName || ''
  agentPush.selectedChatIds = Array.isArray(v.selectedChatIds) ? [...v.selectedChatIds] : []
  agentPush.botOptions = Array.isArray(v.botOptions) ? v.botOptions : []
  agentPush.hint = v.hint || ''
}

function agentBotOptionLabel(b) {
  if (!b) return ''
  const name = b.name || b.botKey || ''
  const feat = b.featureCode ? ` · ${featureLabel(b.featureCode)}` : ''
  const cred = b.hasSecret ? '' : ' · 缺 Secret'
  return `${name}（${b.botKey}${feat}${cred}）`
}

function selectBot(id) {
  activeBotId.value = id
  applyBot(bots.value.find((b) => b.id === id))
}

async function load(preferBotId) {
  loading.value = true
  try {
    applyView(await fetchBotAdminConfig(), preferBotId)
  } catch (e) {
    ElMessage.error(e.message || '加载失败')
  } finally {
    loading.value = false
  }
}

async function saveCurrentBot() {
  if (!form.id) return
  saving.value = true
  try {
    // 群配置不改私信：保留现有 dm 通道与收件人
    const channels = groupChannelsOnly(form.pushChannels)
    if (dmForm.botId === form.id && (dmForm.events.length || dmForm.adminEvents.length)) channels.push('dm')
    else if (dmForm.botId !== form.id) {
      const current = bots.value.find((b) => b.id === form.id)
      if (Array.isArray(current?.pushChannels) && current.pushChannels.includes('dm')) {
        channels.push('dm')
      }
    }
    const payload = {
      name: form.name,
      botKey: form.botKey,
      purpose: form.purpose,
      appId: form.appId,
      featureCode: form.featureCode || '',
      enabled: form.enabled,
      boundChatIds: form.selectedChatIds,
      selectedChatIds: form.selectedChatIds,
      pushChannels: showTemplates.value ? channels : undefined,
      templates: showTemplates.value ? form.templates : undefined
    }
    if (form.appSecret) payload.appSecret = form.appSecret
    applyView(await updateBot(form.id, payload), form.id)
    ElMessage.success('已保存到数据库')
  } catch (e) {
    ElMessage.error(e.message || '保存失败')
  } finally {
    saving.value = false
  }
}

async function saveDmConfig() {
  if (!dmForm.botId) {
    ElMessage.warning('请先配置外发泰国单据提醒机器人')
    return
  }
  dmSaving.value = true
  try {
    const outth = bots.value.find((b) => b.id === dmForm.botId)
    const channels = groupChannelsOnly(outth?.pushChannels || ['text', 'image'])
    if (dmForm.events.length || dmForm.adminEvents.length) channels.push('dm')
    applyView(await updateBot(dmForm.botId, {
      pushChannels: channels,
      dmEvents: [...dmForm.events],
      dmAdminEvents: [...dmForm.adminEvents]
    }), activeBotId.value)
    ElMessage.success('外发泰国私信已保存')
  } catch (e) {
    ElMessage.error(e.message || '保存私信配置失败')
  } finally {
    dmSaving.value = false
  }
}

async function removeBot() {
  if (!form.id) return
  try {
    await ElMessageBox.confirm(`确定删除机器人「${form.name}」？`, '删除确认', { type: 'warning' })
  } catch (_) {
    return
  }
  deleting.value = true
  try {
    applyView(await deleteBot(form.id))
    ElMessage.success('已删除')
  } catch (e) {
    ElMessage.error(e.message || '删除失败')
  } finally {
    deleting.value = false
  }
}

function openCreateBot() {
  Object.assign(newBot, {
    name: '',
    botKey: '',
    appId: '',
    appSecret: '',
    purpose: '',
    featureCode: ''
  })
  botDialog.value = true
}

async function submitCreateBot() {
  saving.value = true
  try {
    const data = await createBot({ ...newBot })
    botDialog.value = false
    applyView(data, data?.createdBotId)
    ElMessage.success('机器人已创建')
  } catch (e) {
    ElMessage.error(e.message || '创建失败')
  } finally {
    saving.value = false
  }
}

async function sendTest() {
  testing.value = true
  try {
    await saveCurrentBot()
    const data = await testBotNotify({
      botId: form.id,
      eventKey: activeEvent.value,
      chatIds: form.selectedChatIds
    })
    ElMessage.success(`群测试已发送（${data?.sent ?? 0} 个群）`)
  } catch (e) {
    ElMessage.error(e.message || '测试失败')
  } finally {
    testing.value = false
  }
}

async function saveAgentPush() {
  if (!agentPush.configBotId) {
    ElMessage.warning('请先配置 Agent 导出推文件用途的机器人')
    return
  }
  agentPushSaving.value = true
  try {
    applyView(await saveAgentPushConfig({
      enabled: agentPush.enabled,
      senderBotKey: agentPush.senderBotKey || 'pmc',
      selectedChatIds: agentPush.selectedChatIds
    }))
    ElMessage.success('Agent推送已保存')
  } catch (e) {
    ElMessage.error(e.message || '保存失败')
  } finally {
    agentPushSaving.value = false
  }
}

async function sendAgentPushTest() {
  if (!agentPush.senderBotKey) {
    ElMessage.warning('请选择推送机器人')
    return
  }
  if (!agentPush.selectedChatIds.length) {
    ElMessage.warning('请先勾选推送群')
    return
  }
  agentPushTesting.value = true
  try {
    await saveAgentPushConfig({
      enabled: agentPush.enabled,
      senderBotKey: agentPush.senderBotKey,
      selectedChatIds: agentPush.selectedChatIds
    })
    const data = await testBotNotify({
      botKey: agentPush.senderBotKey,
      chatIds: agentPush.selectedChatIds
    })
    ElMessage.success(`群测试已发送（${data?.sent ?? 0} 个群）`)
    await load()
  } catch (e) {
    ElMessage.error(e.message || '测试失败')
  } finally {
    agentPushTesting.value = false
  }
}

async function sendDmTest() {
  if (!dmTestPersonIds.value.length) {
    ElMessage.warning('请先勾选私信测试收件人')
    return
  }
  if (!dmForm.botId) {
    ElMessage.warning('请先配置外发泰国单据提醒机器人')
    return
  }
  dmTesting.value = true
  try {
    const byId = new Map(personsWithOpenId.value.map((p) => [normalizePersonId(p.id), p]))
    const openIds = dmTestPersonIds.value
      .map((id) => byId.get(normalizePersonId(id))?.openId)
      .filter(Boolean)
    if (!openIds.length) {
      ElMessage.warning('所选收件人缺少 open_id')
      return
    }
    const data = await testBotDmNotify({
      botId: dmForm.botId,
      eventKey: dmTestEvent.value || 'created',
      openIds
    })
    const fail = Array.isArray(data?.fail) ? data.fail : []
    if (fail.length) {
      const detail = fail.join('；')
      const hint = String(data?.hint || '')
      ElMessage({
        type: 'warning',
        duration: 12000,
        showClose: true,
        message: `私信成功 ${data?.sent ?? 0}/${data?.total ?? openIds.length}。失败：${detail}${hint ? '。提示：' + hint : ''}`
      })
    } else {
      ElMessage.success(`私信测试已发送给 ${data?.sent ?? 0} 人`)
    }
  } catch (e) {
    ElMessage.error(e.message || '私信测试失败')
  } finally {
    dmTesting.value = false
  }
}

function openCreateChat() {
  chatEditId.value = null
  Object.assign(chatForm, { chatId: '', name: '', remark: '' })
  chatDialog.value = true
}

function openEditChat(row) {
  chatEditId.value = row.id
  Object.assign(chatForm, {
    chatId: row.chatId || '',
    name: row.name || '',
    remark: row.remark || ''
  })
  chatDialog.value = true
}

async function submitChat() {
  saving.value = true
  try {
    const payload = { ...chatForm }
    const data = chatEditId.value
      ? await updateChat(chatEditId.value, payload)
      : await createChat(payload)
    chatDialog.value = false
    applyView(data)
    ElMessage.success('已保存')
  } catch (e) {
    ElMessage.error(e.message || '保存失败')
  } finally {
    saving.value = false
  }
}

async function removeChat(row) {
  try {
    await ElMessageBox.confirm(`确定删除群「${row.name || row.chatId}」？`, '删除确认', { type: 'warning' })
  } catch (_) {
    return
  }
  try {
    applyView(await deleteChat(row.id))
    ElMessage.success('已删除')
  } catch (e) {
    ElMessage.error(e.message || '删除失败')
  }
}

async function doRefreshName(row) {
  refreshingId.value = row.id
  try {
    const data = await refreshChatName(row.id, activeBotId.value)
    if (data?.view) applyView(data.view)
    else await load()
    ElMessage.success(`群名：${data?.name || ''}`)
  } catch (e) {
    ElMessage.error(e.message || '拉取失败')
  } finally {
    refreshingId.value = null
  }
}

function openEditPerson(row) {
  personEditId.value = row.id
  Object.assign(personForm, {
    name: row.name || '',
    openId: row.openId || ''
  })
  personDialog.value = true
}

async function submitPerson() {
  if (!personEditId.value) return
  const openId = String(personForm.openId || '').trim()
  if (openId && !openId.startsWith('ou_')) {
    ElMessage.warning('open_id 应以 ou_ 开头')
    return
  }
  saving.value = true
  try {
    applyView(await updatePerson(personEditId.value, { openId }))
    personDialog.value = false
    ElMessage.success('已保存')
  } catch (e) {
    ElMessage.error(e.message || '保存失败')
  } finally {
    saving.value = false
  }
}

function resetTemplate() {
  const key = activeEvent.value
  if (DEFAULT_TEMPLATES[key]) {
    form.templates = { ...form.templates, [key]: DEFAULT_TEMPLATES[key] }
  }
}

function onTplFocus(e) {
  tplTextarea = e?.target || null
}

function insertToken(token) {
  const key = activeEvent.value
  const cur = String(form.templates[key] || '')
  const el = tplTextarea
  if (el && typeof el.selectionStart === 'number') {
    const start = el.selectionStart
    const end = el.selectionEnd
    const next = cur.slice(0, start) + token + cur.slice(end)
    form.templates = { ...form.templates, [key]: next }
    nextTick(() => {
      el.focus()
      const pos = start + token.length
      el.setSelectionRange(pos, pos)
    })
  } else {
    form.templates = { ...form.templates, [key]: cur + token }
  }
}

async function onAuthReady() {
  if (authIsManager.value) await load()
}

function openRecordsTab() {
  mainTab.value = 'records'
  loadRecords()
}

async function loadRecords(page) {
  if (typeof page === 'number' && page > 0) {
    recordsQuery.page = page
  }
  recordsLoading.value = true
  try {
    const data = await fetchPushOutbox({
      channel: recordsQuery.channel || undefined,
      status: recordsQuery.status || undefined,
      formNo: recordsQuery.formNo || undefined,
      page: recordsQuery.page,
      size: recordsQuery.size
    })
    recordsList.value = Array.isArray(data?.list) ? data.list : []
    recordsTotal.value = Number(data?.total) || 0
    if (data?.page) recordsQuery.page = Number(data.page) || recordsQuery.page
  } catch (e) {
    ElMessage.error(e.message || '加载推送记录失败')
  } finally {
    recordsLoading.value = false
  }
}

function recordStatusLabel(status) {
  const map = { pending: '待发送', sending: '发送中', sent: '成功', failed: '失败' }
  return map[status] || status || '—'
}

function recordStatusType(status) {
  if (status === 'sent') return 'success'
  if (status === 'failed') return 'danger'
  if (status === 'sending') return 'warning'
  return 'info'
}

function openRecordPayload(row) {
  const text = row?.payloadText || '（无正文）'
  ElMessageBox.alert(text, `推送内容 #${row?.id || ''}`, {
    confirmButtonText: '关闭',
    customClass: 'bn-payload-box'
  })
}
</script>

<style scoped>
.bn-root {
  --bn-bg: #f3f0ea;
  --bn-card: #fffdf8;
  --bn-line: #e6ddd0;
  --bn-text: #2c2820;
  --bn-muted: #8a8276;
  --bn-primary: #b8956a;
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  background: var(--bn-bg);
  color: var(--bn-text);
}
.bn-placeholder { flex: 1; }
.bn-topbar {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 12px 16px;
  background: var(--bn-card);
  border-bottom: 1px solid var(--bn-line);
}
.bn-topbar-left { display: flex; align-items: baseline; gap: 10px; min-width: 0; }
.bn-title { margin: 0; font-size: 17px; font-weight: 800; white-space: nowrap; }
.bn-subtitle { font-size: 12px; color: var(--bn-muted); }
.bn-forbidden {
  margin: 24px 16px; padding: 28px; background: var(--bn-card);
  border: 1px solid var(--bn-line); color: var(--bn-muted);
}
.bn-layout { flex: 1; min-height: 0; display: flex; flex-direction: column; overflow: hidden; }
.bn-tabs {
  flex-shrink: 0;
  display: flex;
  gap: 4px;
  padding: 10px 16px 0;
  border-bottom: 1px solid var(--bn-line);
  background: var(--bn-card);
}
.bn-tab {
  padding: 8px 16px;
  border: 1px solid transparent;
  border-bottom: none;
  background: transparent;
  cursor: pointer;
  font-weight: 700;
  color: var(--bn-muted);
}
.bn-tab.active {
  color: var(--bn-text);
  background: var(--bn-bg);
  border-color: var(--bn-line);
  border-radius: 6px 6px 0 0;
}
.bn-pane {
  flex: 1; min-height: 0;
  display: grid;
  grid-template-columns: 240px minmax(0, 1fr);
  overflow: hidden;
}
.bn-pane-chats { grid-template-columns: 1fr; padding: 12px 16px; overflow: auto; }
.bn-bot-aside {
  border-right: 1px solid var(--bn-line);
  padding: 12px;
  overflow: auto;
  display: flex;
  flex-direction: column;
  gap: 8px;
  background: #f7f1e6;
}
.bn-add-btn {
  padding: 10px;
  border: 1px dashed #c9b89a;
  background: #fff;
  cursor: pointer;
  font-weight: 700;
  color: var(--bn-primary);
}
.bn-bot-card {
  text-align: left;
  padding: 10px 12px;
  border: 1px solid var(--bn-line);
  background: var(--bn-card);
  cursor: pointer;
  color: var(--bn-text);
}
.bn-bot-card.active {
  border-color: var(--bn-primary);
  box-shadow: inset 3px 0 0 var(--bn-primary);
  background: rgba(184, 149, 106, 0.08);
}
.bn-bot-card-title { font-size: 13px; font-weight: 800; margin-bottom: 4px; }
.bn-bot-card-purpose { font-size: 11px; color: var(--bn-muted); line-height: 1.4; margin-bottom: 6px; }
.bn-bot-card-meta { display: flex; flex-wrap: wrap; gap: 4px; }
.bn-main { min-width: 0; overflow: auto; padding: 12px 16px 20px; }
.bn-empty-main {
  display: flex; align-items: center; justify-content: center;
  color: var(--bn-muted); font-size: 14px;
}
.bn-card { background: var(--bn-card); border: 1px solid var(--bn-line); margin-bottom: 12px; }
.bn-card-head {
  display: flex; align-items: center; justify-content: space-between;
  padding: 10px 16px; border-bottom: 1px solid var(--bn-line); background: #faf6ef;
}
.bn-card-title { font-size: 14px; font-weight: 700; padding: 12px 16px; border-bottom: 1px solid var(--bn-line); background: #faf6ef; }
.bn-card-head .bn-card-title { padding: 0; border: none; background: transparent; }
.bn-card-actions { display: flex; gap: 8px; }
.bn-form-row {
  display: grid; grid-template-columns: 200px minmax(0, 1fr); gap: 16px;
  padding: 14px 16px; border-bottom: 1px solid #f0e8dc;
}
.bn-label { font-size: 13px; font-weight: 700; margin-bottom: 4px; }
.bn-help { font-size: 12px; color: var(--bn-muted); line-height: 1.45; }
.bn-form-control { min-width: 0; }
.bn-chat-grid { display: flex; flex-wrap: wrap; gap: 10px; width: 100%; }
.bn-channel-grid { display: flex; flex-wrap: wrap; gap: 10px; }
.bn-chat-check { margin: 0 !important; height: auto !important; padding: 10px 12px !important; }
.bn-chat-check :deep(.el-checkbox__label) {
  display: flex; flex-direction: column; gap: 2px; white-space: normal; line-height: 1.35;
}
.bn-at-box { display: flex; flex-direction: column; gap: 8px; width: 100%; }
.bn-at-row { display: flex; gap: 8px; align-items: center; width: 100%; }
.bn-ph-chip.bn-ph-at {
  border-color: #c9896a;
  color: #8a4b2d;
  background: #fff5ef;
}
.bn-chat-id { font-size: 11px; color: var(--bn-muted); font-family: ui-monospace, Consolas, monospace; }
.bn-empty { margin: 0; font-size: 13px; color: var(--bn-muted); }
.bn-dm-hint {
  margin: 0;
  padding: 10px 16px 0;
  font-size: 12px;
  color: var(--bn-muted);
  line-height: 1.5;
}
.bn-dm-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
  margin-top: 12px;
}
.bn-dm-switch-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.bn-dm-switch-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 10px 12px;
  border: 1px solid var(--bn-line);
  background: #fffdf8;
}
.bn-dm-switch-copy { min-width: 0; }
.bn-dm-switch-title { font-size: 13px; font-weight: 700; margin-bottom: 2px; }
.bn-dm-auto-box {
  padding: 12px 14px;
  border: 1px solid var(--bn-line);
  background: #fbf7f0;
  line-height: 1.55;
}
.bn-dm-auto-title {
  margin: 0 0 6px;
  font-size: 13px;
  font-weight: 700;
}
.bn-dm-auto-list {
  margin: 0;
  padding-left: 18px;
  font-size: 13px;
}
.bn-dm-admin-list { margin-top: 10px; }
.bn-empty-id { color: var(--bn-muted); font-style: italic; }
.bn-table { margin: 12px 16px 16px; width: calc(100% - 32px); }
.bn-records-filters {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
  padding: 12px 16px 0;
}
.bn-records-pager {
  display: flex;
  justify-content: flex-end;
  padding: 0 16px 16px;
}
.bn-tpl-card { min-height: 420px; }
.bn-tpl-layout { display: grid; grid-template-columns: 160px minmax(0, 1fr); min-height: 400px; }
.bn-event-list {
  border-right: 1px solid var(--bn-line); padding: 8px;
  display: flex; flex-direction: column; gap: 4px; background: #fbf7f0;
}
.bn-event-item {
  display: flex; flex-direction: column; align-items: flex-start; gap: 2px;
  width: 100%; padding: 10px; border: 1px solid transparent; background: transparent;
  text-align: left; cursor: pointer; color: var(--bn-text);
}
.bn-event-item.active { background: #fff; border-color: var(--bn-line); }
.bn-event-title { font-size: 13px; font-weight: 700; }
.bn-event-desc { font-size: 11px; color: var(--bn-muted); }
.bn-tpl-work { min-width: 0; display: flex; flex-direction: column; padding: 12px; gap: 10px; }
.bn-tpl-toolbar { display: flex; justify-content: space-between; align-items: center; }
.bn-tpl-current { font-weight: 700; font-size: 13px; }
.bn-ph-bar {
  display: flex; flex-wrap: wrap; gap: 6px; align-items: center;
  padding: 8px; background: #f7f1e6; border: 1px solid var(--bn-line);
}
.bn-ph-label { font-size: 12px; color: var(--bn-muted); }
.bn-ph-chip {
  border: 1px solid #d9cdb8; background: #fff; font-size: 12px; padding: 2px 8px; cursor: pointer;
  font-family: ui-monospace, Consolas, monospace;
}
.bn-editor-grid { display: grid; grid-template-columns: 1fr 1fr; gap: 12px; }
.bn-col-label { font-size: 12px; color: var(--bn-muted); font-weight: 600; margin-bottom: 4px; }
.bn-textarea :deep(.el-textarea__inner) {
  font-family: ui-monospace, Consolas, monospace; font-size: 13px; min-height: 260px;
}
.bn-preview {
  margin: 0; min-height: 260px; padding: 12px; border: 1px solid var(--bn-line);
  background: #f7f1e6; white-space: pre-wrap; word-break: break-word; font-size: 13px; overflow: auto;
}
.bn-topbar :deep(.el-button--primary),
.bn-main :deep(.el-button--primary),
.bn-pane-chats :deep(.el-button--primary) {
  --el-button-bg-color: #b8956a;
  --el-button-border-color: #b8956a;
  --el-button-hover-bg-color: #a67c52;
  --el-button-hover-border-color: #a67c52;
}
@media (max-width: 960px) {
  .bn-pane { grid-template-columns: 1fr; }
  .bn-form-row { grid-template-columns: 1fr; }
  .bn-tpl-layout, .bn-editor-grid { grid-template-columns: 1fr; }
}
</style>
