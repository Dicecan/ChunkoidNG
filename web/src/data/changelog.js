export const changelog = [
  {
    version: '1.0.0',
    tag: 'v1.0.0',
    code: 11,
    status: 'current',
    highlight: {
      'zh-CN': '1.0.0 正式版里程碑：投影/结构管理、全局转换记录与 Shizuku 一键导入、Chunker 1.22.1（1.26.70 / 26.4）、全应用 MD3E 统一与网易解密移速修复',
      en: '1.0.0 Stable Release: Schematic & Structure Manager, Conversion History & Shizuku one-click import, Chunker 1.22.1 (1.26.70 / 26.4), unified MD3E UI & NetEase speed fix',
      ja: '1.0.0 正式リリース：回路図・構造管理、変換履歴＆Shizuku ワンクリック導入、Chunker 1.22.1（1.26.70 / 26.4）、MD3E 全面統一＆NetEase 移動速度修正'
    },
    date: {
      'zh-CN': '正式版 Release',
      en: 'Stable Release',
      ja: '正式リリース'
    },
    items: [
      { type: 'feat', text: { 'zh-CN': '全新「投影/结构管理」模块：完整迁移重构 EncoreS2M，支持 .litematic / .schem / .schematic / .mcstructure 多投影拼接、无方块上限 3D/2D 体素预览与 Y 轴剖切、基岩版存档 LevelDB 结构模板扫描与无损导出，内置 14,184 条最新方块映射表。', en: 'New Schematic & Structure Manager migrated from EncoreS2M: multi-format assembly (.litematic/.schem/.schematic/.mcstructure), unlimited-block 3D/2D voxel preview with Y-slicing, Bedrock LevelDB structure template scanning & lossless export, and 14,184 latest block mappings.', ja: 'EncoreS2M を移行した「回路図・構造管理」を新設：多形式の結合配置、ブロック数無制限の 3D/2D プレビュー、統合版 LevelDB 構造テンプレート抽出、最新 14,184 ブロックマッピングを搭載。' } },
      { type: 'feat', text: { 'zh-CN': '全新全局「转换记录」与一键导入体系：全屏 Edge-to-Edge MD3E 底部面板支持记录详情、缓存限额自动回收、多选批量删除与导出进度；支持一键导入国际基岩版（Minecraft PE），以及通过 Shizuku 一键导入网易中国版与 Java 启动器（FCL / Zalith / Pojav，含版本隔离与重名顺延），并支持一键投递缓存存档至其他功能页。', en: 'New edge-to-edge Conversion History & one-click import: record inspector, automatic cache quota cleanup, multi-select deletion, direct Bedrock (Minecraft PE) import, Shizuku one-click import for NetEase Chinese Edition and Java launchers (FCL / Zalith / Pojav) with version isolation & name collision avoidance, plus cross-tool cached world handoff.', ja: '全画面 Edge-to-Edge 対応「変換履歴」＆ワンクリック導入：履歴詳細・キャッシュ自動整理・一括削除・統合版直接導入に加え、Shizuku 経由の NetEase 中国版／Java ランチャー導入とツール間連携に対応。' } },
      { type: 'feat', text: { 'zh-CN': '内置 Chunker CLI 升级至 1.22.1：支持至 Bedrock 1.26.70 与 Java 26.4、新增基岩版 LevelDB 压缩开关与 frostbite / ice_ball 实体映射，并在 APK 升级后自动检测并刷新内置 cli.jar。', en: 'Upgraded bundled Chunker CLI to 1.22.1 with Bedrock 1.26.70 / Java 26.4 support, Bedrock LevelDB compaction toggle, frostbite / ice_ball entity mappings, and automatic cli.jar refresh on app upgrade.', ja: '内蔵 Chunker CLI を 1.22.1 に更新。Bedrock 1.26.70 / Java 26.4 対応、圧縮スイッチ、frostbite / ice_ball エンティティ対応、アップデート時の cli.jar 自動更新を実装。' } },
      { type: 'feat', text: { 'zh-CN': '全应用 Material 3 Expressive (MD3E) 视觉与动效全面统一：抽出共享 MD3E 组件体系并重构全部子页面，统一卡片层级、圆角比例与过渡动效，补全系统「用其他应用打开 / 分享」及 chunkoidng:// 外部文件启动入口。', en: 'Unified Material 3 Expressive (MD3E) UI & motion across all screens with shared components, and added full system "Open with / Share" and chunkoidng:// external file launch routing.', ja: '全画面を Material 3 Expressive (MD3E) 共通コンポーネントで統一し、システム「他のアプリで開く／共有」および chunkoidng:// 外部ファイル起動ルートを整備。' } },
      { type: 'fix', text: { 'zh-CN': '深度修复实体双向转换：补齐村民 adult/baby 裸组件组与 Variant/MarkVariant 彻底解决未交易村民职业丢失与异常幼年化；实现盔甲架 Java ↔ Bedrock 姿态（PoseIndex）与手臂双向还原。', en: 'Deep entity conversion fixes: restored villager adult/baby component groups and Variant/MarkVariant to fix profession loss and unintended baby conversion, and added bidirectional armor stand pose (PoseIndex) & arm restoration.', ja: 'エンティティ双方向変換を大幅修正：村人の adult/baby コンポーネント組と Variant/MarkVariant を補完して職業消失・幼体化を解消し、防具立てのポーズ（PoseIndex）と腕を双方向復元。' } },
      { type: 'fix', text: { 'zh-CN': '修复网易版存档解密后玩家移速异常问题（自动修正 ~local_player 的 minecraft:movement 0.7 → 0.1）；修复外链点击无响应问题。', en: 'Automatically fixes abnormal player movement speed after NetEase save decryption (minecraft:movement 0.7 → 0.1 in ~local_player) and fixed unresponsive external links.', ja: 'NetEase ワールド復号後のプレイヤー移動速度異常（minecraft:movement 0.7 → 0.1）を自動修正し、外部リンクが反応しない不具合を修正。' } },
      { type: 'fix', text: { 'zh-CN': '加固任务恢复与原子提交机制：前台转换支持中途重进直接恢复进度与日志、通知栏支持查看进度与取消；转换与解密输出改为先备份旧目录、失败自动回滚；清除新任务/交接时的旧状态残留。', en: 'Hardened task recovery & atomic commits: live progress/log restoration on re-entry, notification progress/cancel controls, backup-and-rollback atomic commits for conversion & decryption, and clean state reset on new handoffs.', ja: 'タスク復元とアトミック確定を強化：再入場時の進捗・ログ復元、通知バーからの確認・中断、変換・復号のバックアップ＆ロールバック確定、新規タスク開始時の状態初期化を実装。' } },
      { type: 'fix', text: { 'zh-CN': '完善发布工程与安全性：加固 R8 混淆规则保留 Shizuku 反射接口、修复中国版导入外部暂存权限与 Java 导入重名覆盖、改用 BuildConfig 崩溃版本信息与 JAVA_HOME 构建配置，全量 176 条单元测试通过。', en: 'Release engineering & hardening: added R8 keep rules for Shizuku reflection, fixed Chinese Edition external staging permissions and Java import name collisions, switched crash version fallback to BuildConfig, and verified all 176 unit tests.', ja: 'リリース品質と安全性を強化：Shizuku 向け R8 ルール追加、中国版一時フォルダ権限と Java 同名上書きの修正、BuildConfig ベースのクラッシュ情報取得、全 176 件の単体テスト合格。' } }
    ]
  },
  {
    version: 'Beta 0.10.0',
    code: 10,
    status: 'past',
    highlight: {
      'zh-CN': '全新「投影/结构管理」模块、无上限 3D 预览、基岩版存档结构导出、Chunker 1.21.0 与 14,184 条最新映射表',
      en: 'New Schematic & Structure Manager, unlimited 3D preview, Bedrock world structure export, Chunker 1.21.0 & 14,184 latest block mappings',
      ja: '新機能「回路図・構造管理」、無制限 3D プレビュー、統合版ワールド構造エクスポート、Chunker 1.21.0 & 最新 14,184 マッピング'
    },
    date: {
      'zh-CN': '公开测试版',
      en: 'Public Beta',
      ja: '公開ベータ'
    },
    items: [
      { type: 'feat', text: { 'zh-CN': '全新上线「投影/结构管理」模块：完整迁移重构 EncoreS2M，支持 .litematic / .schem / .schematic / .mcstructure 解析、多投影联合拼接、新建或注入 .mcworld 以及直接导出 .mcstructure。', en: 'Introduced the new Schematic & Structure Manager migrated from EncoreS2M, supporting .litematic / .schem / .schematic / .mcstructure, multi-structure assembly, creating/injecting .mcworld, and exporting .mcstructure.', ja: 'EncoreS2M を移行・再構築した「回路図・構造管理」モジュールを新設。.litematic / .schem / .schematic / .mcstructure の変換・複数配置・ワールド注入・.mcstructure 出力に対応。' } },
      { type: 'feat', text: { 'zh-CN': '新增「基岩版存档结构导出」：支持直接扫描 .mcworld / .zip 存档 LevelDB 中的全部 structuretemplate_* 结构模板，支持 3D 预览、单个无损导出 .mcstructure、批量 ZIP 打包与一键转入投影转换。', en: 'Added Bedrock World Structure Export: scan LevelDB structuretemplate_* entries from .mcworld / .zip archives with 3D preview, single .mcstructure export, batch ZIP export, and converter handoff.', ja: '「統合版ワールド構造エクスポート」を追加。.mcworld / .zip 内の LevelDB 構造テンプレートをスキャンし、3D プレビュー・個別/一括 ZIP 出力に対応。' } },
      { type: 'feat', text: { 'zh-CN': '彻底去除体素预览的方块数量上限，采用扁平 BitSet 遮挡剔除与自适应 LOD 步长/画布缩放，并修复 90°/270° 非正方形旋转错位问题。', en: 'Removed the preview block count cap using flat BitSet occlusion culling and adaptive LOD/scaling, and fixed 90°/270° non-square rotation coordinates.', ja: 'ボクセルプレビューのブロック数上限を撤廃し、BitSet 遮蔽カリングと適応 LOD を導入。90°/270° 回転時の座標ずれも修正。' } },
      { type: 'feat', text: { 'zh-CN': '内置 Chunker CLI 内核升级至 1.21.0，方块映射表同步升级至 14,184 条最新规则（覆盖 1.21+ 苍白橡木、铜灯、试炼密室等新方块）。', en: 'Upgraded bundled Chunker CLI to 1.21.0 and expanded built-in Java → Bedrock block mappings to 14,184 up-to-date entries (covering 1.21+ Pale Oak, Copper Bulb, Trial Chambers, etc.).', ja: '内蔵 Chunker CLI を 1.21.0 に更新し、Java → Bedrock ブロックマッピングを最新 14,184 件へ大幅拡充。' } },
      { type: 'fix', text: { 'zh-CN': '修复基岩版 SubChunk storageVersion 9 解码偏移、多投影 pasteAir 覆盖、方块实体世界坐标与合并、以及映射器跨版本缓存冲突等问题。', en: 'Fixed Bedrock SubChunk storageVersion 9 decoding, per-placement pasteAir handling, block entity world coordinates/merging, and cross-version mapper cache isolation.', ja: '統合版 SubChunk storageVersion 9 のデコード、複数配置時の pasteAir、ブロックエンティティ座標とマージ、マッパーのバージョンキャッシュ分離を修正。' } }
    ]
  },
  {
    version: 'Beta 0.9',
    code: 9,
    status: 'past',
    highlight: {
      'zh-CN': '低版本 Android 配色修复、深浅色手动切换、MAID™ 系统版本展示与网易解密直达转换',
      en: 'Android 11 & below palette fix, manual light/dark theme switch, MAID™ OS info & NetEase decrypt handoff',
      ja: 'Android 11以下配色修正、明暗手動切替、MAID™ OS情報表示、NetEase復号マップ直接引き渡し'
    },
    date: {
      'zh-CN': '公开测试版',
      en: 'Public Beta',
      ja: '公開ベータ'
    },
    items: [
      { type: 'fix', text: { 'zh-CN': '修复 Android 11 及以下不支持动态取色设备的浅色容器发绿异常与状态栏图标配色，并同步禁用无效的动态取色开关。', en: 'Fixed light surface tint overflow and status bar contrast on Android 11 and below where dynamic color is unsupported.', ja: 'Android 11以下でダイナミックカラー非対応時のライトテーマ配色崩れとステータスバー視認性を修正。' } },
      { type: 'feat', text: { 'zh-CN': '「深色模式跟随系统」支持自由开关，关闭后可即时手动切换浅色模式与深色模式。', en: 'Made "Dark Mode Follows System" toggleable with instant manual Light/Dark theme switching.', ja: '「ダークモードをシステムに同期」の切替に対応し、オフ時にライト／ダークを手動切替可能に。' } },
      { type: 'feat', text: { 'zh-CN': 'MAID™ 巡检看板与诊断报告新增系统版本（Android 版本与 API 级别）展示；网易解密完成后支持直接携带解密地图跳转版本转换，并新增终端横屏彩蛋。', en: 'Added Android OS version to MAID™ dashboard & reports, added direct decrypted-map handoff to World Converter, and added a new landscape terminal easter egg.', ja: 'MAID™ ダッシュボードにOSバージョン表示を追加し、NetEase復号マップの変換引き渡しと新イースターエッグを実装。' } }
    ]
  },
  {
    version: 'Beta 0.8',
    code: 8,
    status: 'past',
    highlight: {
      'zh-CN': '游戏规则跨端同步、载具/容器/马匹属性与猫/潜影贝颜色修复、导出安全性加固',
      en: 'Cross-edition gamerule sync, entity/vehicle/container/color fixes & hardened export integrity',
      ja: 'ゲームルール同期、エンティティ・乗り物・コンテナ・色変換の修正とエクスポート安全性強化'
    },
    date: {
      'zh-CN': '公开测试版',
      en: 'Public Beta',
      ja: '公開ベータ'
    },
    items: [
      { type: 'feat', text: { 'zh-CN': '新增 Java ↔ 基岩版游戏规则（GameRules）自动同步，完整迁移生物破坏（mobGriefing）等关键世界规则。', en: 'Added automatic Java ↔ Bedrock gamerule synchronization, preserving key world rules such as mobGriefing.', ja: 'Java ↔ 統合版間のゲームルール（mobGriefing 等）の自動同期を追加。' } },
      { type: 'fix', text: { 'zh-CN': '修复空矿车/船持久化丢失、漏斗矿车物品与启用状态丢失、竹筏/白杨木船变体映射，以及马匹速度与跳跃力属性缺失问题。', en: 'Fixed missing persistence on empty minecarts/boats, hopper minecart items/active state, bamboo raft & poplar boat variants, and equine movement/jump attributes.', ja: '空トロッコ・ボートの永続化、ホッパー付きトロッコのアイテム・有効状態、竹イカダ・ポプラボート変種、馬の移動・跳躍属性を修正。' } },
      { type: 'fix', text: { 'zh-CN': '修复猫花色（含旧版 CatType 与未知回退）及潜影贝颜色（Variant/Color/定义组）双向转换偏差，并加固导出归档与路径安全。', en: 'Fixed cat variant fallback/legacy CatType and shulker color (Variant/Color/definitions) mapping, and hardened archive export integrity.', ja: 'ネコの品種フォールバック・旧 CatType およびシュルカーの色変換を修正し、エクスポートの安全性を強化。' } }
    ]
  },
  {
    version: 'Beta 0.7',
    code: 7,
    status: 'past',
    highlight: {
      'zh-CN': '生物与实体全量双向迁移引擎、全新 MAID™ 女仆安全与性能治理底座',
      en: 'Smart entity migration pipeline, MAID™ governance architecture and inspection dashboard',
      ja: '生物・エンティティ全量双方向変換エンジン、MAID™ メイド統合セキュリティ基盤'
    },
    date: {
      'zh-CN': '公开测试版',
      en: 'Public Beta',
      ja: '公開ベータ'
    },
    items: [
      { type: 'feat', text: { 'zh-CN': '首创全量生物与实体智能迁移引擎（JE ↔ BE 双向及同平台跨版本），打破上游 Chunker 仅 4 种装饰实体的限制，彻底攻克空壳实体、交易丢失与血量崩溃痛点。', en: 'Introduced smart bi-directional entity migration pipeline (JE ↔ BE and same-platform cross-version), overcoming upstream Chunker limitations and fixing empty shells, trade loss, and health crashes.', ja: '生物・エンティティの全量双方向変換エンジン（JE ↔ BE および同プラットフォーム世代間）を新設。空洞エンティティや取引消失、体力型クラッシュを根底から解消。' } },
      { type: 'feat', text: { 'zh-CN': '全量解析与双向换算村民交易表（Offers.Recipes），完整保留经验修补等附魔书、绿宝石交换比、补货次数、职业等级与价格乘数。', en: 'Full bi-directional villager trade offer mapping (Offers.Recipes), preserving enchanted books (e.g. Mending), emerald trades, tiers, uses, and price multipliers.', ja: '村人の取引表（Offers.Recipes）を双方向で完全換算。修繕などのエンチャント本、エメラルドレート、レベル、利用回数を完全に維持。' } },
      { type: 'feat', text: { 'zh-CN': '重构跨区块实体拓扑挂接算法，修复猪与栅栏跨区块拴绳断裂消失、船/矿车/马匹等载具与乘客跨区块解绑脱节问题。', en: 'Rebuilt cross-chunk entity topology linking, fixing severed cross-chunk leashes and detached vehicle-passenger pairs (boats, minecarts, leashed animals).', ja: 'チャンク間エンティティ参照トポロジーを再構築。チャンクを跨ぐ首ひも消失や、ボート・トロッコ・馬と乗員の分離問題を解決。' } },
      { type: 'feat', text: { 'zh-CN': '新增同平台跨版本实体流水线：支持 Java 1.17 前后实体 MCA 分离与合并、1.20.5 装备格式字典化，以及基岩版 LevelDB actorprefix/digp 迁移。', en: 'Added same-platform cross-version entity pipelines: handling Java 1.17+ entity MCA separation, 1.20.5 equipment format adaptation, and Bedrock LevelDB actor migration.', ja: '同プラットフォーム間バージョン移行パイプラインを追加：Java 1.17+ エンティティMCA分離、1.20.5 装備辞書変換、統合版 LevelDB actor 移行に対応。' } },
      { type: 'feat', text: { 'zh-CN': '全新集成 MAID™ (Managed Architecture for Integrity & Defense) 女仆统一安全与性能治理框架，收敛全模块防御与配额。', en: 'Introduced the MAID™ (Managed Architecture for Integrity & Defense) unified security and resource governance framework.', ja: '統合セキュリティ・性能ガバナンス基盤 MAID™（メイド™）を導入し、全モジュールの防護とクォータを集約。' } },
      { type: 'feat', text: { 'zh-CN': '首创资源超标「温和截断（Gentle Truncation）」策略与 100 条定长无锁环形审计体系，超限材质帧与超大 MIDI 音符自动安全修剪不崩溃。', en: 'Pioneered "Gentle Truncation" and lock-free ring-buffer audit logging, safely clamping oversized frames and MIDI notes without crashing.', ja: '「安全切詰（Gentle Truncation）」とリングバッファ監査ログを導入。上限超過のアニメフレームや巨大 MIDI を安全にトリミング。' } },
      { type: 'feat', text: { 'zh-CN': '新增设置「女仆™ 巡检看板」弹窗，支持设备体征总览、生效配额查看、实时拦截流与一键复制诊断报告。', en: 'Added "MAID™ Inspection Dashboard" dialog in Settings with device metrics, active quotas, live audit events and report export.', ja: '設定に「メイド™ 巡回ダッシュボード」を追加。端末スペック、有効制限、リアルタイム監査ログの閲覧とコピーに対応。' } },
      { type: 'fix', text: { 'zh-CN': '优化偏好设置卡片排版，解决双操作按钮导致的标题与说明单字纵向换行挤压问题。', en: 'Optimized Settings card layout, fixing title text vertical stacking caused by dual button widths.', ja: '設定画面のカードレイアウトを改善し、ボタン配置によるタイトルの縦長崩れを解消。' } }
    ]
  },
  {
    version: 'Beta 0.6',
    code: 6,
    status: 'past',
    highlight: {
      'zh-CN': '自适应硬件调优、首次启动欢迎向导、独立崩溃诊断与机型稳定性优化',
      en: 'Adaptive hardware tuning, welcome wizard, crash diagnostics and stability',
      ja: 'ハードウェア適応チューニング、初回ウィザード、クラッシュ診断と安定性向上'
    },
    date: {
      'zh-CN': '公开测试版',
      en: 'Public Beta',
      ja: '公開ベータ'
    },
    items: [
      { type: 'feat', text: { 'zh-CN': '新增自适应硬件调优体系（低内存/均衡/激进/自定义），根据设备 RAM 与核心数动态调整沙箱堆内存与 I/O 缓冲区。', en: 'Added adaptive hardware tuning (Low Memory / Balanced / Aggressive / Custom) based on device RAM and CPU cores.', ja: '端末の RAM と CPU コア数に応じてサンドボックスのメモリと I/O を最適化する適応チューニングを追加。' } },
      { type: 'feat', text: { 'zh-CN': '新增首次启动欢迎向导与权限申请引导，简化新用户初始化流程。', en: 'Added first-launch welcome wizard and permission guide for smoother setup.', ja: '初回起動ウィザードと権限案内を追加し、初期設定をスムーズにしました。' } },
      { type: 'feat', text: { 'zh-CN': '材质包双版本双向深度转换工坊，支持 Blockstates 与模型重构、动画帧安全展开与熔断。', en: 'Two-way resource pack conversion workshop with blockstates/model reconstruction and safe animation frame expansion.', ja: 'リソースパックの双方向ディープ変換工房を追加。モデル再構築とアニメーションフレームの安全な展開に対応。' } },
      { type: 'feat', text: { 'zh-CN': 'MIDI 转红石音乐与超平坦工坊，支持音符盒多音轨解析、蛇形回路走线、LevelDB 区块直写。', en: 'MIDI to redstone music and superflat workshop with multi-track parsing, serpentine routing and direct LevelDB chunk writing.', ja: 'MIDI からレッドストーン音楽・超平坦工房を追加。音符ブロックのマルチトラック解析、蛇行配線、LevelDB チャンクへの直接書き込みに対応。' } },
      { type: 'feat', text: { 'zh-CN': '独立崩溃诊断与安全导出系统，采用独立进程展示，具备 Binder 溢出防护与 4KB 安全截断。', en: 'Standalone crash diagnostics and safe export running in an isolated process with Binder overflow protection.', ja: '分離プロセスで動作するクラッシュ診断と安全な書き出し機能を追加。' } },
      { type: 'feat', text: { 'zh-CN': '网易版存档被动加密能力与 LevelDB 异或流式解密。', en: 'Passive encryption and streaming XOR decryption for NetEase saves.', ja: 'NetEase 版セーブのパッシブ暗号化と LevelDB XOR ストリーミング復号に対応。' } },
      { type: 'fix', text: { 'zh-CN': '加固 LevelDB 与 NBT 核心引擎，修复缓存驱逐断言与小端字符数导致的损坏问题。', en: 'Hardened LevelDB and NBT engines, fixing cache eviction assertion and endian string issues.', ja: 'LevelDB と NBT エンジンを強化し、キャッシュ退避アサーションなどの不具合を修正。' } }
    ]
  }
]

export const roadmap = [
  {
    title: { 'zh-CN': '正式版签名与分发', en: 'Official signing and distribution', ja: '正式版の署名と配布' },
    desc: { 'zh-CN': '替换开发签名，建立正式发布与校验流程。', en: 'Replace the development signing key and establish an official release and verification process.', ja: '開発用署名を置き換え、正式リリースと検証の流れを整備します。' }
  },
  {
    title: { 'zh-CN': '更多语言支持', en: 'More languages', ja: '対応言語の拡充' },
    desc: { 'zh-CN': '在现有中 / 英 / 日基础上扩展更多界面语言。', en: 'Extend beyond the current Chinese / English / Japanese support.', ja: '現在の中国語 / 英語 / 日本語に加えて、対応言語をさらに増やします。' }
  },
  {
    title: { 'zh-CN': '转换引擎版本跟进', en: 'Keep pace with the engine', ja: '変換エンジンの追随' },
    desc: { 'zh-CN': '持续跟进上游 Chunker 引擎，扩展支持的游戏版本。', en: 'Follow the upstream Chunker engine to expand supported game versions.', ja: '上流の Chunker エンジンを追跡し、対応するゲームバージョンを拡大します。' }
  },
  {
    title: { 'zh-CN': '性能与体积优化', en: 'Performance and size', ja: '性能とサイズの最適化' },
    desc: { 'zh-CN': '优化运行环境体积与大型存档的内存占用。', en: 'Optimize the runtime footprint and memory use on large worlds.', ja: '実行環境のサイズと、大きなワールドでのメモリ使用量を最適化します。' }
  }
]
