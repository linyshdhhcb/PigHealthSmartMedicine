import { h, type FunctionalComponent } from 'vue'
import { HugeiconsIcon } from '@hugeicons/vue'
import {
  Add01Icon, AiChat02Icon, Alert02Icon, AlertCircleIcon, Analytics01Icon,
  Archive02Icon, ArrowDown02Icon, ArrowExpand01Icon, ArrowLeft01Icon, ArrowLeft02Icon,
  ArrowRight01Icon, ArrowTurnBackwardIcon, ArrowUp01Icon, ArrowUp02Icon, BookEditIcon,
  BookOpen01Icon, Briefcase01Icon, Building03Icon, Calendar03Icon, Cancel01Icon,
  CancelCircleIcon, CheckmarkCircle02Icon, ClipboardCheckIcon, Clock01Icon, ComputerIcon,
  Copy01Icon, CubeIcon, DashboardSquare01Icon, Delete02Icon, DeleteColumnIcon,
  DeleteRowIcon, Download04Icon, EraserIcon, Exchange01Icon, File02Icon,
  FileAttachmentIcon, FileExportIcon, FileValidationIcon, FileViewIcon, FilterHorizontalIcon,
  FloppyDiskIcon, GitCompareIcon, GridViewIcon, Heading02Icon, Heading03Icon,
  House01Icon, Image01Icon, ImageAdd01Icon, InboxIcon, InsertColumnIcon,
  InsertRowIcon, Key01Icon, Layers01Icon, LeftToRightListNumberIcon, Link01Icon,
  ListViewIcon, Location01Icon, Login01Icon, Logout01Icon, Mail01Icon,
  MailOpen01Icon, MedicalFileIcon, Medicine02Icon, MessageQuestionIcon,
  MinusSignIcon, MoreHorizontalIcon, Notification02Icon, NotificationOff02Icon, PackageAddIcon,
  PackageRemoveIcon, ParagraphIcon, ParagraphBulletsPoint01Icon, PauseIcon, PencilEdit02Icon,
  PlayIcon, PlugSocketIcon, PrescriptionIcon, QuoteUpIcon, Redo02Icon,
  RefreshIcon, Refresh01Icon, RotateLeft01Icon, Search01Icon, SentIcon,
  Settings01Icon, Share05Icon, Shield01Icon, SignatureIcon, StopCircleIcon,
  Table01Icon, Tag01Icon, Task01Icon, TaskDaily01Icon, TextBoldIcon,
  TextItalicIcon, TextStrikethroughIcon, ThermometerIcon, ThumbsUpIcon, Tick02Icon,
  TransactionHistoryIcon, Undo02Icon, Unlink01Icon, Upload04Icon, UserIcon,
  UserAdd01Icon, UserGroupIcon, UserShield01Icon, UserSwitchIcon, ViewIcon,
  WeightScaleIcon,
} from '@hugeicons/core-free-icons'

// Element Plus renders the icon slot, including its loading replacement and spacing.
function glyph(icon: typeof Add01Icon): FunctionalComponent {
  return () => h(HugeiconsIcon, { icon, class: 'mz-action-icon', size: 16, 'aria-hidden': 'true', focusable: false })
}

export const retry = glyph(Refresh01Icon)
export const logout = glyph(Logout01Icon)
export const invite = glyph(MailOpen01Icon)
export const back = glyph(ArrowLeft02Icon)
export const enter = glyph(Login01Icon)
export const unlink = glyph(Unlink01Icon)
export const list = glyph(ListViewIcon)
export const clear = glyph(EraserIcon)
export const older = glyph(ArrowUp02Icon)
export const newer = glyph(ArrowDown02Icon)
export const book = glyph(BookOpen01Icon)
export const question = glyph(MessageQuestionIcon)
export const send = glyph(SentIcon)
export const search = glyph(Search01Icon)
export const cancel = glyph(Cancel01Icon)
export const returnEdit = glyph(ArrowTurnBackwardIcon)
export const check = glyph(Tick02Icon)
export const publish = glyph(Share05Icon)
export const undo = glyph(Undo02Icon)
export const edit = glyph(PencilEdit02Icon)
export const report = glyph(AlertCircleIcon)
export const tracking = glyph(TaskDaily01Icon)
export const task = glyph(Task01Icon)
export const reset = glyph(RotateLeft01Icon)
export const add = glyph(Add01Icon)
export const connect = glyph(PlugSocketIcon)
export const copy = glyph(Copy01Icon)
export const history = glyph(TransactionHistoryIcon)
export const save = glyph(FloppyDiskIcon)
export const refresh = glyph(RefreshIcon)
export const view = glyph(ViewIcon)
export const verify = glyph(CheckmarkCircle02Icon)
export const image = glyph(Image01Icon)
export const uploadImage = glyph(ImageAdd01Icon)
export const filter = glyph(FilterHorizontalIcon)
export const download = glyph(Download04Icon)
export const caseFile = glyph(MedicalFileIcon)
export const tag = glyph(Tag01Icon)
export const attach = glyph(FileAttachmentIcon)
export const assistant = glyph(AiChat02Icon)
export const prescription = glyph(PrescriptionIcon)
export const sign = glyph(SignatureIcon)
export const pause = glyph(PauseIcon)
export const remove = glyph(Delete02Icon)
export const returnFile = glyph(FileExportIcon)
export const grid = glyph(GridViewIcon)
export const weight = glyph(WeightScaleIcon)
export const link = glyph(Link01Icon)
export const archive = glyph(Archive02Icon)
export const clock = glyph(Clock01Icon)
export const upload = glyph(Upload04Icon)
export const stockIn = glyph(PackageAddIcon)
export const warning = glyph(Alert02Icon)
export const settings = glyph(Settings01Icon)
export const more = glyph(MoreHorizontalIcon)
export const medicine = glyph(Medicine02Icon)
export const plan = glyph(Calendar03Icon)
export const assign = glyph(UserAdd01Icon)
export const prev = glyph(ArrowLeft01Icon)
export const next = glyph(ArrowRight01Icon)
export const review = glyph(FileValidationIcon)
export const transfer = glyph(UserSwitchIcon)
export const reject = glyph(CancelCircleIcon)
export const bellOff = glyph(NotificationOff02Icon)
export const bell = glyph(Notification02Icon)
export const mail = glyph(Mail01Icon)
export const locate = glyph(Location01Icon)
export const authorize = glyph(UserShield01Icon)
export const building = glyph(Building03Icon)
export const cube = glyph(CubeIcon)
export const minus = glyph(MinusSignIcon)
export const topView = glyph(Layers01Icon)
export const sensor = glyph(ThermometerIcon)
export const overview = glyph(DashboardSquare01Icon)
export const compare = glyph(GitCompareIcon)
export const like = glyph(ThumbsUpIcon)
export const page = glyph(FileViewIcon)
export const switchIndex = glyph(Exchange01Icon)
export const recall = glyph(PackageRemoveIcon)
export const fit = glyph(ArrowExpand01Icon)
export const rowAdd = glyph(InsertRowIcon)
export const colAdd = glyph(InsertColumnIcon)
export const rowDelete = glyph(DeleteRowIcon)
export const colDelete = glyph(DeleteColumnIcon)
export const tableDelete = glyph(Table01Icon)
export const stop = glyph(StopCircleIcon)
export const play = glyph(PlayIcon)
export const key = glyph(Key01Icon)
export const collapse = glyph(ArrowUp01Icon)
export const inbox = glyph(InboxIcon)
export const user = glyph(UserIcon)
export const monitor = glyph(ComputerIcon)
export const members = glyph(UserGroupIcon)
export const chart = glyph(Analytics01Icon)
export const shield = glyph(Shield01Icon)
export const audit = glyph(ClipboardCheckIcon)
export const farm = glyph(House01Icon)
export const briefcase = glyph(Briefcase01Icon)
export const document = glyph(File02Icon)
export const draft = glyph(BookEditIcon)
export const table = glyph(Table01Icon)

export const editor: Record<string, FunctionalComponent> = {
  paragraph: glyph(ParagraphIcon),
  h2: glyph(Heading02Icon),
  h3: glyph(Heading03Icon),
  bold: glyph(TextBoldIcon),
  italic: glyph(TextItalicIcon),
  strike: glyph(TextStrikethroughIcon),
  bullet: glyph(ParagraphBulletsPoint01Icon),
  ordered: glyph(LeftToRightListNumberIcon),
  quote: glyph(QuoteUpIcon),
  table,
  undo,
  redo: glyph(Redo02Icon),
}

const navigation: Record<string, FunctionalComponent> = {
  dashboard: overview,
  'smart-farm': cube,
  'digital-screen': monitor,
  inspection: audit,
  incidents: report,
  triage: enter,
  casebook: caseFile,
  care: task,
  animals: tag,
  prevention: shield,
  prescriptions: prescription,
  medicineStock: medicine,
  catalogReviews: review,
  assistant,
  catalog: book,
  articleAdmin: draft,
  articles: document,
  reviews: verify,
  library: book,
  models: settings,
  handovers: transfer,
  accounts: user,
  farms: farm,
  houses: building,
  pens: grid,
  batches: archive,
  balances: grid,
  'stock-events': history,
  'stock-reviews': tracking,
  members,
  invitations: invite,
  'audit-events': audit,
  sessions: monitor,
}

export function forPage(page?: string) {
  return navigation[page ?? ''] ?? overview
}

// These are fixed UI commands from the role-specific action lists, never user content.
const commands: Record<string, FunctionalComponent> = {
  全部: grid, 兽医: caseFile, 管理: briefcase, 养殖: farm,
  待接诊: clock, 接诊中: caseFile, 待复查: review, 执行中: play, 待补充: edit, 已结案: check, 待分派: assign,
  巡检: audit, 异常: report, 耗时: clock, 病例轮次: caseFile, 防疫: shield,
  核查差异: verify, 确认交接: verify, 核对回执: verify, 复核通过并派发: verify, 专业确认: verify, 复查完成: verify, 复查: verify, 申请复核: verify,
  查看核查: view, 查看进度: view, 查看详情: view,
  盘点更正: edit, 填写巡检: edit, 调整计划: edit, 追加更正: edit, 会诊意见: edit, 现场事实: edit, 调整方案: edit, 制定方案: edit,
  撤销管理权: unlink, 撤销上报: unlink, 撤回处方: unlink,
  全部下线: logout, 退场: logout, 退出登录: logout,
  重发验证码: mail, 重发邀请: mail,
  暂停: pause, 暂停计划: pause, 冻结: pause, 停用: pause,
  授予管理权: authorize, 调整授权: authorize, 重新授权: authorize,
  启用: play, 恢复: play, 恢复计划: play, 开始巡检: play, 开始执行: play,
  紧急接任: transfer, 转交: transfer, 交接防疫计划: transfer,
  接受交接: check, 全部完成: check, 确认调整: check, 确认整批计划: check,
  取消交接: cancel, 撤销任务: cancel, 关闭异常: cancel, 维持关闭: cancel, 取消值班: cancel, 取消剩余任务: cancel, 终止任务: cancel, 取消整批草稿: cancel,
  存栏轨迹: history, 历史补传: history,
  归档: archive,
  撤销: undo,
  移除设备: remove,
  有帮助: like,
  内容有误: warning, 引用不符: warning, 信息不全: warning, 报告受阻: warning,
  分派: assign, 改派: assign, 重新分派: assign, 改派补充: assign, 分派兽医: assign, 指定复核人: assign, 派发任务: assign,
  执行反馈: task, 部分完成: task, 记录实际执行: task,
  待核实项: question,
  临时上报: report,
  新建计划: plan, 安排值班: plan,
  接诊: enter, 重新接诊: enter,
  新建病例: caseFile,
  关联病例: link, 判定重复: link,
  退回补充: returnEdit, 退回修订: returnEdit,
  补充材料: attach,
  提交复核: send, 提交现场记录: send,
  确认解除限制: key,
}

export function byLabel(label?: string) {
  return commands[label ?? ''] ?? view
}
