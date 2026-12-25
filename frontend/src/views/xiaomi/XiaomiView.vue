<template>
  <div class="page-stack">
    <PageHeader title="米家设备" subtitle="通过局域网 miIO / MIoT 接入小米设备，查看数据并直接调试">
      <el-button :icon="Refresh" @click="load">刷新</el-button>
      <template v-if="auth.isAdmin">
        <el-button :icon="Search" :loading="discoverLoading" @click="scanLan">扫描局域网</el-button>
        <el-button :icon="Upload" @click="openImport">导入设备</el-button>
        <el-button type="primary" :icon="Plus" @click="openCreate">添加设备</el-button>
      </template>
    </PageHeader>

    <el-alert
      v-if="auth.isAdmin"
      type="info"
      :closable="false"
      show-icon
      title="后台会定时扫描局域网：已导入 token 的设备自动发现并添加/更新 IP；新设备只需在「导入设备」粘贴一次米家 token 导出内容。"
    />

    <section v-if="loading || devices.length" v-loading="loading" class="xiaomi-grid">
      <article v-for="device in devices" :key="device.id" class="m3-card xiaomi-card">
        <div class="card-head">
          <div class="device-title">
            <span class="device-icon">
              <el-icon><Cpu /></el-icon>
            </span>
            <div class="device-title-text">
              <div class="device-name">{{ device.name }}</div>
              <div class="m3-label text-dim">{{ device.model || '待识别型号' }}</div>
            </div>
          </div>
          <StatusChip :status="device.online === 1 ? 'ONLINE' : 'OFFLINE'" />
        </div>

        <div class="info-row">
          <span class="m3-label text-dim">房间</span>
          <span>{{ device.roomName || '未分配房间' }}</span>
        </div>
        <div class="info-row">
          <span class="m3-label text-dim">地址</span>
          <span class="mono">{{ device.host }}:54321</span>
        </div>
        <div class="info-row">
          <span class="m3-label text-dim">固件</span>
          <span>{{ device.firmware || '—' }}</span>
        </div>
        <div class="info-row">
          <span class="m3-label text-dim">最近轮询</span>
          <span>{{ relativeTime(device.lastPollAt) }} · 每 {{ device.pollIntervalSeconds }} 秒</span>
        </div>

        <div v-if="device.lastError" class="error-box m3-label">{{ device.lastError }}</div>

        <div class="tag-row">
          <el-tag v-if="device.enabled !== 1" type="info" effect="plain" round size="small">已禁用</el-tag>
          <el-tag :type="device.hasToken ? 'success' : 'danger'" effect="plain" round size="small">
            {{ device.hasToken ? 'Token 已保存' : '缺少 Token' }}
          </el-tag>
          <el-tag v-if="device.specAvailable" type="info" effect="plain" round size="small">
            MIoT-Spec 已缓存
          </el-tag>
          <el-tag v-else type="warning" effect="plain" round size="small">待获取 Spec</el-tag>
        </div>
        <div v-if="device.remark" class="m3-label text-muted">{{ device.remark }}</div>

        <div class="card-actions">
          <el-button type="primary" size="small" @click="openDebug(device)">调试</el-button>
          <el-button
            size="small"
            :loading="refreshingId === device.id"
            @click="refreshDevice(device)"
          >
            刷新数据
          </el-button>
          <template v-if="auth.isAdmin">
            <el-button size="small" @click="openEdit(device)">编辑</el-button>
            <el-button size="small" type="danger" text @click="removeDevice(device)">删除</el-button>
          </template>
        </div>
      </article>
    </section>

    <section v-else class="m3-card">
      <EmptyState
        :icon="Cpu"
        title="还没有米家设备"
        description="添加设备需要设备在同一局域网内，并准备好 32 位 token。平台通过本地 miIO 协议直连，不经过米家云。"
      >
        <el-button v-if="auth.isAdmin" type="primary" :icon="Plus" @click="openCreate">
          添加设备
        </el-button>
      </EmptyState>
    </section>

    <!-- 添加 / 编辑 -->
    <el-dialog v-model="dialogVisible" :title="editing ? '编辑米家设备' : '添加米家设备'" width="580px">
      <el-form ref="formRef" :model="form" :rules="rules" label-position="top">
        <div class="form-grid">
          <el-form-item label="房间" prop="roomId">
            <el-select v-model="form.roomId" placeholder="可不选" clearable style="width: 100%">
              <el-option v-for="room in rooms" :key="room.id" :label="room.name" :value="room.id" />
            </el-select>
          </el-form-item>
          <el-form-item label="设备名称" prop="name">
            <el-input v-model="form.name" maxlength="64" placeholder="例如：小米鱼缸" />
          </el-form-item>
        </div>

        <el-form-item label="设备 IP / 主机名" prop="host">
          <el-input v-model="form.host" maxlength="255" placeholder="192.168.1.60" />
        </el-form-item>
        <div class="field-hint m3-label text-muted">
          只允许内网 / 私有地址（10/8、172.16/12、192.168/16、100.64/10、IPv6 ULA）；设备需与中枢在同一局域网。
        </div>

        <el-form-item label="设备 Token（32 位十六进制）" prop="token">
          <el-input
            v-model="form.token"
            type="password"
            show-password
            maxlength="64"
            :placeholder="editing?.hasToken ? '已保存，留空保持不变' : '从米家账号 / 备份中导出的 token'"
          />
          <div class="field-hint m3-label text-muted">
            Token 使用 AES-GCM 加密存储，接口只返回是否已配置；修改 APP_SECRET_KEY 后需重新填写。
          </div>
        </el-form-item>

        <div class="form-grid">
          <el-form-item label="轮询间隔（秒）" prop="pollIntervalSeconds">
            <el-input-number
              v-model="form.pollIntervalSeconds"
              :min="5"
              :max="3600"
              controls-position="right"
              style="width: 100%"
            />
          </el-form-item>
          <el-form-item label="启用轮询">
            <el-switch v-model="form.enabled" />
          </el-form-item>
        </div>

        <el-form-item label="备注" prop="remark">
          <el-input v-model="form.remark" maxlength="128" placeholder="可选" />
        </el-form-item>
        <div class="field-hint m3-label text-muted">
          型号可留空：首次刷新时会通过 miIO.info 自动识别，并从 MIoT-Spec 拉取属性与动作定义。请先在米家 App 中开启设备的局域网控制（如有该开关）。
        </div>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveDevice">保存</el-button>
      </template>
    </el-dialog>

    <!-- 调试面板 -->
    <el-dialog
      v-model="debugVisible"
      :title="debugDevice ? `调试 · ${debugDevice.name}` : '调试'"
      width="980px"
      top="5vh"
      destroy-on-close
      @closed="onDebugClosed"
    >
      <div v-if="debugDevice" class="debug-body">
        <div class="debug-top">
          <div class="debug-meta">
            <span>型号：<span class="mono">{{ debugDevice.model || '—' }}</span></span>
            <span>地址：<span class="mono">{{ debugDevice.host }}:54321</span></span>
            <span>固件：{{ debugDevice.firmware || '—' }}</span>
            <span>设备 ID：<span class="mono">{{ debugDevice.did || '—' }}</span></span>
            <StatusChip :status="debugDevice.online === 1 ? 'ONLINE' : 'OFFLINE'" />
          </div>
          <el-button size="small" :loading="debugRefreshing" @click="refreshDebug(false)">
            刷新数据
          </el-button>
        </div>

        <el-alert
          v-if="debugDevice.lastError"
          type="warning"
          :closable="false"
          show-icon
          :title="debugDevice.lastError"
          class="debug-error"
        />

        <el-tabs v-model="activeTab">
          <el-tab-pane label="属性调试" name="properties">
            <div v-loading="debugLoading" class="tab-body">
              <EmptyState
                v-if="!spec"
                :icon="Cpu"
                title="还没有 MIoT-Spec"
                :description="specError || '点击「刷新数据」连接设备并自动获取型号与 Spec。'"
              >
                <el-button type="primary" :loading="debugRefreshing" @click="refreshDebug(false)">
                  刷新数据
                </el-button>
              </EmptyState>

              <template v-else>
                <div
                  v-for="service in servicesWithProperties"
                  :key="service.siid"
                  class="service-block"
                >
                  <div class="service-title">
                    <span class="service-label">
                      {{ service.label || service.name || `服务 ${service.siid}` }}
                    </span>
                    <span class="m3-label text-dim">
                      {{ service.name }} · siid={{ service.siid }}
                    </span>
                  </div>
                  <el-table :data="service.properties" size="small">
                    <el-table-column label="属性" min-width="180">
                      <template #default="{ row }">
                        <div class="prop-name">{{ row.label || row.name || row.slug }}</div>
                        <div class="m3-label text-dim">
                          {{ row.name }} · {{ row.siid }}.{{ row.piid }}
                        </div>
                      </template>
                    </el-table-column>
                    <el-table-column label="当前值" min-width="140">
                      <template #default="{ row }">
                        <span class="value-text">{{ formatPropertyValue(row) }}</span>
                      </template>
                    </el-table-column>
                    <el-table-column label="写入 / 调试" min-width="250">
                      <template #default="{ row }">
                        <div v-if="isWritable(row)" class="write-row">
                          <template v-if="row.valueList && row.valueList.length">
                            <el-select
                              v-model="editValues[propKey(row)]"
                              size="small"
                              style="width: 150px"
                            >
                              <el-option
                                v-for="option in row.valueList"
                                :key="String(option.value)"
                                :label="option.label || option.description || String(option.value)"
                                :value="option.value"
                              />
                            </el-select>
                          </template>
                          <template v-else-if="row.format === 'bool'">
                            <el-switch v-model="editValues[propKey(row)]" />
                          </template>
                          <template v-else-if="isNumericFormat(row.format)">
                            <el-input-number
                              v-model="editValues[propKey(row)]"
                              :min="numberMin(row)"
                              :max="numberMax(row)"
                              :step="numberStep(row)"
                              size="small"
                              controls-position="right"
                              style="width: 140px"
                            />
                          </template>
                          <template v-else>
                            <el-input
                              v-model="editValues[propKey(row)]"
                              size="small"
                              style="width: 190px"
                            />
                          </template>
                          <el-button
                            size="small"
                            type="primary"
                            :loading="writingKey === propKey(row)"
                            @click="writeProperty(row)"
                          >
                            写入
                          </el-button>
                        </div>
                        <span v-else class="m3-label text-dim">只读</span>
                      </template>
                    </el-table-column>
                  </el-table>
                </div>
              </template>
            </div>
          </el-tab-pane>

          <el-tab-pane label="动作" name="actions">
            <div class="tab-body">
              <EmptyState
                v-if="!spec"
                :icon="MagicStick"
                title="还没有 MIoT-Spec"
                description="请先刷新数据识别型号。"
              />
              <EmptyState
                v-else-if="!servicesWithActions.length"
                :icon="MagicStick"
                title="没有可执行动作"
                description="该型号的 MIoT-Spec 中没有定义动作。"
              />
              <div v-else class="action-list">
                <div
                  v-for="service in servicesWithActions"
                  :key="service.siid"
                  class="service-block"
                >
                  <div class="service-title">
                    <span class="service-label">
                      {{ service.label || service.name || `服务 ${service.siid}` }}
                    </span>
                    <span class="m3-label text-dim">siid={{ service.siid }}</span>
                  </div>
                  <div
                    v-for="action in service.actions"
                    :key="actionKey(action)"
                    class="action-card"
                  >
                    <div class="action-head">
                      <div class="prop-name">{{ action.label || action.name || action.slug }}</div>
                      <div class="m3-label text-dim">
                        {{ action.name }} · siid={{ action.siid }} aiid={{ action.aiid }}
                      </div>
                    </div>
                    <div v-if="action.inputs.length" class="action-inputs">
                      <div
                        v-for="(input, idx) in action.inputs"
                        :key="idx"
                        class="action-input-row"
                      >
                        <span class="m3-label text-muted">
                          {{ input.label || input.name || `参数 ${idx + 1}` }}
                        </span>
                        <template v-if="input.valueList && input.valueList.length">
                          <el-select
                            v-model="actionInputs[actionKey(action)][idx]"
                            size="small"
                            style="width: 160px"
                          >
                            <el-option
                              v-for="option in input.valueList"
                              :key="String(option.value)"
                              :label="option.label || option.description || String(option.value)"
                              :value="option.value"
                            />
                          </el-select>
                        </template>
                        <template v-else-if="input.format === 'bool'">
                          <el-switch v-model="actionInputs[actionKey(action)][idx]" />
                        </template>
                        <template v-else-if="isNumericFormat(input.format)">
                          <el-input-number
                            v-model="actionInputs[actionKey(action)][idx]"
                            :min="numberMin(input)"
                            :max="numberMax(input)"
                            :step="numberStep(input)"
                            size="small"
                            controls-position="right"
                            style="width: 140px"
                          />
                        </template>
                        <template v-else>
                          <el-input
                            v-model="actionInputs[actionKey(action)][idx]"
                            size="small"
                            style="width: 180px"
                          />
                        </template>
                        <span v-if="input.unit" class="m3-label text-dim">{{ input.unit }}</span>
                      </div>
                    </div>
                    <div class="action-foot">
                      <el-button
                        type="primary"
                        size="small"
                        :loading="runningActionKey === actionKey(action)"
                        @click="runAction(action)"
                      >
                        执行动作
                      </el-button>
                    </div>
                    <pre
                      v-if="actionResultText[actionKey(action)]"
                      class="result-pre mono"
                    >{{ actionResultText[actionKey(action)] }}</pre>
                  </div>
                </div>
              </div>
            </div>
          </el-tab-pane>

          <el-tab-pane label="原始调试" name="raw">
            <div class="tab-body">
              <el-alert
                v-if="!auth.isAdmin"
                type="info"
                :closable="false"
                show-icon
                title="原始调试仅管理员可用。"
              />
              <template v-else>
                <div class="raw-toolbar">
                  <span class="m3-label text-muted">快捷模板</span>
                  <el-button size="small" @click="fillRaw('get')">读属性</el-button>
                  <el-button size="small" @click="fillRaw('set')">写属性</el-button>
                  <el-button size="small" @click="fillRaw('action')">执行动作</el-button>
                  <el-button size="small" @click="fillRaw('info')">设备信息</el-button>
                </div>
                <el-input
                  v-model="rawText"
                  type="textarea"
                  :rows="10"
                  class="mono raw-input"
                  placeholder='{"method":"get_properties","params":[{"did":"2-6","siid":2,"piid":6}]}'
                />
                <div class="raw-actions">
                  <el-button type="primary" :loading="rawSending" @click="sendRaw">
                    发送请求
                  </el-button>
                  <span class="m3-label text-dim">
                    method + params 会直接发往设备的 miIO 协议（管理员操作会写入审计）
                  </span>
                </div>
                <div v-if="rawResultText" class="raw-result">
                  <div class="m3-label text-dim">设备响应</div>
                  <pre class="result-pre mono">{{ rawResultText }}</pre>
                </div>
              </template>
            </div>
          </el-tab-pane>
        </el-tabs>
      </div>
      <template #footer>
        <el-button @click="debugVisible = false">关闭</el-button>
      </template>
    </el-dialog>

    <!-- 批量导入 token -->
    <el-dialog v-model="importVisible" title="导入米家设备" width="680px" @closed="onImportClosed">
      <p class="m3-label text-muted import-desc">
        粘贴 Xiaomi-cloud-tokens-extractor 导出的 JSON 文件内容（推荐 <span class="mono">-o tokens.json</span>），
        也支持控制台文本块（NAME/ID/IP/TOKEN/MODEL）或 JSONL。平台会按设备 ID 加密保存 token，并自动创建/更新设备。
      </p>
      <el-input
        v-model="importText"
        type="textarea"
        :rows="12"
        class="mono import-input"
        placeholder='[{"did":"123456789","name":"客厅插座","model":"cuco.plug.cp1m","localip":"192.168.1.60","token":"00112233445566778899aabbccddeeff"}]'
      />
      <div class="import-hint m3-label text-dim">
        没有内网 IP 的设备会先保存 token；之后局域网发现到该设备会自动添加。导入内容不会回显 token。
      </div>
      <div v-if="importResult" class="import-result">
        <el-alert
          :type="importResult.errors.length ? 'warning' : 'success'"
          :closable="false"
          show-icon
          :title="`共 ${importResult.total} 条：新建 ${importResult.created}，更新 ${importResult.updated}，仅保存 token ${importResult.stored}，跳过 ${importResult.skipped}`"
        />
        <ul v-if="importResult.errors.length" class="import-errors m3-label">
          <li v-for="(item, index) in importResult.errors" :key="index">{{ item }}</li>
        </ul>
      </div>
      <template #footer>
        <el-button @click="importVisible = false">关闭</el-button>
        <el-button type="primary" :loading="importLoading" @click="submitImport">开始导入</el-button>
      </template>
    </el-dialog>

    <!-- 局域网扫描结果 -->
    <el-dialog v-model="discoverVisible" title="局域网扫描结果" width="720px">
      <template v-if="discoverResult">
        <el-alert
          :type="discoverResult.unknown > 0 ? 'warning' : 'success'"
          :closable="false"
          show-icon
          :title="`发现 ${discoverResult.discovered} 台设备：自动添加 ${discoverResult.added}，更新 ${discoverResult.updated}，未知 token ${discoverResult.unknown}`"
        />
        <p v-if="discoverResult.unknown > 0" class="m3-label text-muted discover-hint">
          未知设备尚未导入 token：请在「导入设备」粘贴 token 导出内容，之后后台会自动添加。
        </p>
        <el-table v-if="discoverResult.items.length" :data="discoverResult.items" size="small">
          <el-table-column prop="ip" label="IP" width="150" />
          <el-table-column prop="did" label="设备 ID" min-width="140" />
          <el-table-column label="名称" min-width="140">
            <template #default="{ row }">{{ row.name || '—' }}</template>
          </el-table-column>
          <el-table-column label="状态" width="120">
            <template #default="{ row }">
              <el-tag v-if="row.added" type="success" effect="light" round size="small">已自动添加</el-tag>
              <el-tag v-else-if="row.known" type="info" effect="light" round size="small">已存在</el-tag>
              <el-tag v-else type="warning" effect="light" round size="small">未知 token</el-tag>
            </template>
          </el-table-column>
        </el-table>
        <EmptyState
          v-else
          :icon="Cpu"
          title="没有发现米家设备"
          description="请确认设备与中枢在同一局域网，并在米家 App 中开启局域网控制（如有该开关）。"
        />
      </template>
      <template #footer>
        <el-button @click="discoverVisible = false">关闭</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Cpu, MagicStick, Plus, Refresh, Search, Upload } from '@element-plus/icons-vue'
import PageHeader from '@/components/PageHeader.vue'
import StatusChip from '@/components/StatusChip.vue'
import EmptyState from '@/components/EmptyState.vue'
import { xiaomiApi } from '@/api/xiaomi'
import { roomApi } from '@/api/room'
import { useAuthStore } from '@/stores/auth'
import type {
  Room,
  XiaomiAction,
  XiaomiDevice,
  XiaomiDiscoverResponse,
  XiaomiImportResponse,
  XiaomiProperty,
  XiaomiSpec,
  XiaomiValueOption
} from '@/types'
import { relativeTime } from '@/utils/format'

const auth = useAuthStore()

const devices = ref<XiaomiDevice[]>([])
const rooms = ref<Room[]>([])
const loading = ref(false)
const refreshingId = ref<number | null>(null)

const dialogVisible = ref(false)
const saving = ref(false)
const editing = ref<XiaomiDevice | null>(null)
const formRef = ref<FormInstance>()
const form = reactive({
  roomId: undefined as number | undefined,
  name: '',
  host: '',
  token: '',
  pollIntervalSeconds: 15,
  enabled: true,
  remark: ''
})

const rules = computed<FormRules>(() => ({
  name: [
    { required: true, message: '请输入设备名称', trigger: 'blur' },
    { max: 64, message: '设备名称最长 64 位', trigger: 'blur' }
  ],
  host: [
    { required: true, message: '请输入设备 IP 或主机名', trigger: 'blur' },
    { max: 255, message: '主机地址过长', trigger: 'blur' }
  ],
  token: editing.value
    ? [
        {
          validator: (_rule, value, callback) => {
            const text = value == null ? '' : String(value).trim()
            if (!text || /^[0-9a-fA-F]{32}$/.test(text)) {
              callback()
            } else {
              callback(new Error('token 必须是 32 位十六进制字符串'))
            }
          },
          trigger: 'blur'
        }
      ]
    : [
        { required: true, message: '请输入 token', trigger: 'blur' },
        {
          pattern: /^[0-9a-fA-F]{32}$/,
          message: 'token 必须是 32 位十六进制字符串',
          trigger: 'blur'
        }
      ]
}))

const debugVisible = ref(false)
const debugDevice = ref<XiaomiDevice | null>(null)
const debugLoading = ref(false)
const debugRefreshing = ref(false)
const spec = ref<XiaomiSpec | null>(null)
const specError = ref('')
const activeTab = ref('properties')
const editValues = ref<Record<string, any>>({})
const writingKey = ref('')
const actionInputs = ref<Record<string, any[]>>({})
const runningActionKey = ref('')
const actionResultText = ref<Record<string, string>>({})
const rawText = ref(defaultRaw('get'))
const rawSending = ref(false)
const rawResultText = ref('')

const importVisible = ref(false)
const importText = ref('')
const importLoading = ref(false)
const importResult = ref<XiaomiImportResponse | null>(null)

const discoverVisible = ref(false)
const discoverLoading = ref(false)
const discoverResult = ref<XiaomiDiscoverResponse | null>(null)

const servicesWithProperties = computed(
  () => spec.value?.services.filter((service) => (service.properties?.length ?? 0) > 0) ?? []
)
const servicesWithActions = computed(
  () => spec.value?.services.filter((service) => (service.actions?.length ?? 0) > 0) ?? []
)

function propKey(prop: { siid: number; piid: number }): string {
  return `${prop.siid}.${prop.piid}`
}

function actionKey(action: { siid: number; aiid: number }): string {
  return `${action.siid}.${action.aiid}`
}

function isWritable(prop: XiaomiProperty): boolean {
  return Array.isArray(prop.access) && prop.access.includes('write')
}

function isNumericFormat(format?: string): boolean {
  const value = (format || '').toLowerCase()
  return [
    'uint8',
    'uint16',
    'uint32',
    'uint64',
    'int8',
    'int16',
    'int32',
    'int64',
    'float',
    'double'
  ].includes(value)
}

function numberMin(prop: { format: string; valueRange?: number[] }): number | undefined {
  if (prop.valueRange && prop.valueRange.length >= 2) {
    return prop.valueRange[0]
  }
  const format = (prop.format || '').toLowerCase()
  const mins: Record<string, number> = {
    uint8: 0,
    uint16: 0,
    uint32: 0,
    uint64: 0,
    int8: -128,
    int16: -32768,
    int32: -2147483648,
    int64: -9007199254740991
  }
  return mins[format]
}

function numberMax(prop: { format: string; valueRange?: number[] }): number | undefined {
  if (prop.valueRange && prop.valueRange.length >= 2) {
    return prop.valueRange[1]
  }
  const format = (prop.format || '').toLowerCase()
  const maxs: Record<string, number> = {
    uint8: 255,
    uint16: 65535,
    uint32: 4294967295,
    uint64: 9007199254740991,
    int8: 127,
    int16: 32767,
    int32: 2147483647,
    int64: 9007199254740991
  }
  return maxs[format]
}

function numberStep(prop: { format: string; valueRange?: number[] }): number {
  if (prop.valueRange && prop.valueRange.length >= 3 && prop.valueRange[2] > 0) {
    return prop.valueRange[2]
  }
  const format = (prop.format || '').toLowerCase()
  return format === 'float' || format === 'double' ? 0.1 : 1
}

function defaultValue(prop: {
  format?: string
  valueRange?: number[]
  valueList?: XiaomiValueOption[]
}): any {
  if (prop.valueList && prop.valueList.length) {
    return prop.valueList[0].value
  }
  const format = (prop.format || '').toLowerCase()
  if (format === 'bool') {
    return false
  }
  if (isNumericFormat(format)) {
    return prop.valueRange && prop.valueRange.length ? prop.valueRange[0] : 0
  }
  return ''
}

function formatPropertyValue(prop: XiaomiProperty): string {
  const state = debugDevice.value?.state ?? {}
  const value = state[propKey(prop)]
  if (value === undefined || value === null) {
    return '未读取'
  }
  if (prop.valueList && prop.valueList.length) {
    const found = prop.valueList.find((option) => String(option.value) === String(value))
    if (found) {
      const label = found.label || found.description || String(found.value)
      return prop.unit ? `${label} ${prop.unit}` : label
    }
  }
  if (typeof value === 'boolean') {
    return value ? '开' : '关'
  }
  return prop.unit ? `${String(value)} ${prop.unit}` : String(value)
}

function defaultRaw(kind: 'get' | 'set' | 'action' | 'info'): string {
  const templates: Record<string, unknown> = {
    get: {
      method: 'get_properties',
      params: [{ did: '2-6', siid: 2, piid: 6 }]
    },
    set: {
      method: 'set_properties',
      params: [{ did: 'set-2-2', siid: 2, piid: 2, value: true }]
    },
    action: {
      method: 'action',
      params: { did: 'call-2-1', siid: 2, aiid: 1, in: [1] }
    },
    info: {
      method: 'miIO.info',
      params: []
    }
  }
  return JSON.stringify(templates[kind], null, 2)
}

function fillRaw(kind: 'get' | 'set' | 'action' | 'info') {
  rawText.value = defaultRaw(kind)
}

async function load() {
  loading.value = true
  try {
    const [deviceList, roomList] = await Promise.all([xiaomiApi.list(), roomApi.list()])
    devices.value = deviceList
    rooms.value = roomList
  } finally {
    loading.value = false
  }
}

function openCreate() {
  editing.value = null
  Object.assign(form, {
    roomId: undefined,
    name: '',
    host: '',
    token: '',
    pollIntervalSeconds: 15,
    enabled: true,
    remark: ''
  })
  dialogVisible.value = true
  formRef.value?.clearValidate()
}

function openEdit(device: XiaomiDevice) {
  editing.value = device
  Object.assign(form, {
    roomId: device.roomId,
    name: device.name,
    host: device.host,
    token: '',
    pollIntervalSeconds: device.pollIntervalSeconds || 15,
    enabled: device.enabled === 1,
    remark: device.remark || ''
  })
  dialogVisible.value = true
  formRef.value?.clearValidate()
}

async function saveDevice() {
  if (!formRef.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return

  saving.value = true
  try {
    const payload = {
      roomId: typeof form.roomId === 'number' ? form.roomId : null,
      name: form.name.trim(),
      host: form.host.trim(),
      token: form.token.trim() || undefined,
      pollIntervalSeconds: form.pollIntervalSeconds,
      enabled: form.enabled,
      remark: form.remark.trim()
    }
    if (editing.value) {
      await xiaomiApi.update(editing.value.id, payload)
      ElMessage.success('米家设备已更新')
    } else {
      await xiaomiApi.create(payload)
      ElMessage.success('米家设备已添加')
    }
    dialogVisible.value = false
    await load()
  } finally {
    saving.value = false
  }
}

function openImport() {
  importText.value = ''
  importResult.value = null
  importVisible.value = true
}

function onImportClosed() {
  importResult.value = null
}

async function submitImport() {
  const content = importText.value.trim()
  if (!content) {
    ElMessage.warning('请粘贴 token 导出内容')
    return
  }
  importLoading.value = true
  try {
    const res = await xiaomiApi.importDevices(content)
    importResult.value = res
    ElMessage.success(`导入完成：新建 ${res.created}，更新 ${res.updated}，仅保存 token ${res.stored}`)
    await load()
  } finally {
    importLoading.value = false
  }
}

async function scanLan() {
  discoverLoading.value = true
  try {
    const res = await xiaomiApi.discover()
    discoverResult.value = res
    discoverVisible.value = true
    if (res.added > 0 || res.updated > 0) {
      await load()
    }
  } finally {
    discoverLoading.value = false
  }
}

async function removeDevice(device: XiaomiDevice) {
  try {
    await ElMessageBox.confirm(
      `删除后不可恢复，确定删除米家设备「${device.name}」吗？`,
      '删除米家设备',
      { type: 'warning', confirmButtonText: '删除', confirmButtonClass: 'el-button--danger' }
    )
  } catch {
    return
  }
  await xiaomiApi.remove(device.id)
  ElMessage.success('米家设备已删除')
  await load()
}

async function refreshDevice(device: XiaomiDevice) {
  refreshingId.value = device.id
  try {
    const updated = await xiaomiApi.refresh(device.id)
    const index = devices.value.findIndex((item) => item.id === updated.id)
    if (index >= 0) {
      devices.value[index] = updated
    }
    ElMessage.success('已刷新设备数据')
  } catch {
    try {
      devices.value = await xiaomiApi.list()
    } catch {
      // ignore
    }
  } finally {
    refreshingId.value = null
  }
}

async function openDebug(device: XiaomiDevice) {
  debugDevice.value = { ...device }
  debugVisible.value = true
  activeTab.value = 'properties'
  spec.value = null
  specError.value = ''
  editValues.value = {}
  actionInputs.value = {}
  actionResultText.value = {}
  rawResultText.value = ''
  rawText.value = defaultRaw('get')
  debugLoading.value = true
  try {
    const fresh = await xiaomiApi.get(device.id)
    debugDevice.value = fresh
    if (fresh.specAvailable) {
      try {
        spec.value = await xiaomiApi.spec(device.id)
        resetEditors()
      } catch (e) {
        specError.value = e instanceof Error ? e.message : '获取 MIoT-Spec 失败'
      }
    } else {
      specError.value = '设备尚未获取 MIoT-Spec，请点击「刷新数据」连接设备并识别型号。'
    }
  } catch {
    // 错误提示由 request 拦截器统一处理
  } finally {
    debugLoading.value = false
  }
}

function resetEditors() {
  const values: Record<string, any> = {}
  const inputs: Record<string, any[]> = {}
  if (spec.value && debugDevice.value) {
    const state = debugDevice.value.state ?? {}
    for (const service of spec.value.services) {
      for (const prop of service.properties ?? []) {
        if (isWritable(prop)) {
          const key = propKey(prop)
          const current = state[key]
          values[key] = current === undefined || current === null ? defaultValue(prop) : current
        }
      }
      for (const action of service.actions ?? []) {
        inputs[actionKey(action)] = (action.inputs ?? []).map((input) => defaultValue(input))
      }
    }
  }
  editValues.value = values
  actionInputs.value = inputs
}

function onDebugClosed() {
  debugDevice.value = null
  spec.value = null
  specError.value = ''
}

async function refreshDebug(silent: boolean) {
  if (!debugDevice.value) return
  const id = debugDevice.value.id
  debugRefreshing.value = true
  try {
    const updated = await xiaomiApi.refresh(id)
    debugDevice.value = updated
    const index = devices.value.findIndex((item) => item.id === updated.id)
    if (index >= 0) {
      devices.value[index] = updated
    }
    if (updated.specAvailable) {
      spec.value = await xiaomiApi.spec(updated.id)
      resetEditors()
    }
    if (!silent) {
      ElMessage.success('已刷新设备数据')
    }
  } catch {
    try {
      debugDevice.value = await xiaomiApi.get(id)
    } catch {
      // ignore
    }
  } finally {
    debugRefreshing.value = false
  }
}

async function writeProperty(prop: XiaomiProperty) {
  if (!debugDevice.value) return
  const key = propKey(prop)
  const value = editValues.value[key]
  if (value === undefined || value === null) {
    ElMessage.warning('请输入要写入的值')
    return
  }
  writingKey.value = key
  try {
    const res = await xiaomiApi.setProperty(debugDevice.value.id, prop.siid, prop.piid, value)
    debugDevice.value = { ...debugDevice.value, state: res.state }
    const index = devices.value.findIndex((item) => item.id === debugDevice.value?.id)
    if (index >= 0) {
      devices.value[index] = { ...devices.value[index], state: res.state }
    }
    ElMessage.success(res.message || '属性已写入')
  } finally {
    writingKey.value = ''
  }
}

async function runAction(action: XiaomiAction) {
  if (!debugDevice.value) return
  const key = actionKey(action)
  const params = actionInputs.value[key] ?? []
  runningActionKey.value = key
  try {
    const res = await xiaomiApi.callAction(debugDevice.value.id, action.siid, action.aiid, params)
    actionResultText.value = {
      ...actionResultText.value,
      [key]: JSON.stringify(res.result ?? {}, null, 2)
    }
    if (res.state) {
      debugDevice.value = { ...debugDevice.value, state: res.state }
    }
    ElMessage.success(res.message || '动作已执行')
    await refreshDebug(true)
  } finally {
    runningActionKey.value = ''
  }
}

async function sendRaw() {
  if (!debugDevice.value) return
  let parsed: unknown
  try {
    parsed = JSON.parse(rawText.value)
  } catch {
    ElMessage.warning('请求不是合法的 JSON')
    return
  }
  if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) {
    ElMessage.warning('请求必须是 JSON 对象')
    return
  }
  const request = parsed as Record<string, unknown>
  if (typeof request.method !== 'string' || !request.method.trim()) {
    ElMessage.warning('缺少 method')
    return
  }
  rawSending.value = true
  try {
    const res = await xiaomiApi.raw(debugDevice.value.id, request.method.trim(), request.params ?? [])
    rawResultText.value = JSON.stringify(res.result ?? {}, null, 2)
    ElMessage.success('请求成功')
  } finally {
    rawSending.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.xiaomi-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(320px, 1fr));
  gap: 16px;
  min-height: 120px;
}

.xiaomi-card {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 20px;
}

.card-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 10px;
  margin-bottom: 4px;
}

.device-title {
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 0;
}

.device-icon {
  width: 40px;
  height: 40px;
  border-radius: 12px;
  background: var(--m3-primary-container);
  color: var(--m3-on-primary-container);
  display: grid;
  place-items: center;
  font-size: 20px;
  flex: none;
}

.device-title-text {
  min-width: 0;
}

.device-name {
  font-weight: 600;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.info-row {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  font-size: 13px;
}

.error-box {
  padding: 8px 10px;
  border-radius: var(--m3-radius-sm);
  background: var(--m3-error-container);
  color: var(--m3-on-error-container);
  line-height: 1.5;
  word-break: break-all;
}

.tag-row {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
  min-height: 22px;
  margin-top: 4px;
}

.card-actions {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
  margin-top: 6px;
}

.form-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 16px;
}

.field-hint {
  margin: -4px 0 16px;
  line-height: 1.6;
}

.debug-body {
  min-height: 260px;
}

.debug-top {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  margin-bottom: 12px;
}

.debug-meta {
  display: flex;
  align-items: center;
  gap: 8px 18px;
  flex-wrap: wrap;
  font-size: 13px;
  color: var(--m3-on-surface-variant);
}

.debug-error {
  margin-bottom: 12px;
}

.tab-body {
  min-height: 220px;
  padding-top: 4px;
}

.service-block {
  margin-bottom: 20px;
}

.service-title {
  display: flex;
  align-items: baseline;
  gap: 10px;
  flex-wrap: wrap;
  margin-bottom: 8px;
}

.service-label {
  font-weight: 600;
  font-size: 15px;
}

.prop-name {
  font-weight: 500;
}

.value-text {
  font-weight: 500;
  word-break: break-all;
}

.write-row {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.action-list {
  display: flex;
  flex-direction: column;
}

.action-card {
  padding: 14px;
  border-radius: var(--m3-radius-lg);
  background: var(--m3-surface-container);
  margin-bottom: 10px;
}

.action-head {
  margin-bottom: 10px;
}

.action-inputs {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin-bottom: 10px;
}

.action-input-row {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.action-foot {
  display: flex;
  align-items: center;
  gap: 10px;
}

.result-pre {
  margin: 10px 0 0;
  padding: 12px;
  border-radius: var(--m3-radius-md);
  background: var(--m3-surface-container-lowest);
  border: 1px solid var(--m3-outline-variant);
  font-size: 12px;
  line-height: 1.6;
  overflow: auto;
  max-height: 220px;
  white-space: pre-wrap;
  word-break: break-all;
}

.raw-toolbar {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  margin-bottom: 10px;
}

.raw-input :deep(textarea) {
  font-family: "JetBrains Mono", "SFMono-Regular", Consolas, "Liberation Mono", monospace;
  font-size: 12px;
  line-height: 1.6;
}

.raw-actions {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
  margin-top: 12px;
}

.raw-result {
  margin-top: 14px;
}

.import-desc {
  margin: 0 0 12px;
  line-height: 1.6;
}

.import-input :deep(textarea) {
  font-family: "JetBrains Mono", "SFMono-Regular", Consolas, "Liberation Mono", monospace;
  font-size: 12px;
  line-height: 1.6;
}

.import-hint {
  margin-top: 8px;
  line-height: 1.5;
}

.import-result {
  margin-top: 14px;
}

.import-errors {
  margin: 8px 0 0;
  padding-left: 18px;
  color: var(--m3-warning);
  line-height: 1.7;
}

.discover-hint {
  margin: 10px 0 12px;
  line-height: 1.5;
}

@media (max-width: 620px) {
  .form-grid {
    grid-template-columns: 1fr;
  }
}
</style>
