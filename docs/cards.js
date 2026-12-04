// 每日 3 分钟 Android 高级知识闪卡题库
// 以后想加新题，直接往这个数组末尾追加对象即可！
window.FLASHCARDS = [
  // ==================== 一、事件总线（6张） ====================
  {
    id: "eb-1",
    category: "事件总线",
    question: "手写事件总线时，正向表和反向表分别存什么？为什么用 CopyOnWriteArrayList？",
    answer: "正向表存【事件类型(Class) → 订阅者回调列表】，用于发消息时查表回调（注意：存的是回调路由，不是数据！）；反向表存【订阅者 → 它订阅的事件类型列表】，用于 unregister 时精准清理防泄漏。",
    tip: "口诀：CopyOnWriteArrayList 写时复制，专门防止 post() 遍历回调时触发 register/unregister 抛出 ConcurrentModificationException！",
    code: "ConcurrentHashMap<Class<*>, CopyOnWriteArrayList<Subscription>>"
  },
  {
    id: "eb-2",
    category: "事件总线",
    question: "LiveDataBus 为什么天生有“数据倒灌”？SharedFlow 怎么解决的？",
    answer: "LiveData 内部有 mVersion（初始-1，发一次+1），新注册的观察者 mLastVersion 也是 -1。分发时判断 if (mLastVersion >= mVersion) 才拦截，因为 -1 < 0 没被拦住，立刻收到历史旧值！",
    tip: "口诀：SharedFlow 默认 replay = 0 不缓存历史，新订阅者只收订阅后的新事件，从根源消灭数据倒灌。",
    code: "MutableSharedFlow<Any>(replay = 0, extraBufferCapacity = 64)"
  },
  {
    id: "eb-3",
    category: "事件总线",
    question: "SharedFlow 做事件总线时，为什么不配 extraBufferCapacity 调用 tryEmit() 会丢消息？",
    answer: "当 replay = 0 且 extraBufferCapacity = 0（默认值）时，缓冲区容量为 0；而 tryEmit() 是非挂起函数不能等待，无处暂存就会直接返回 false 静默丢掉所有事件！",
    tip: "口诀：全局 SharedFlow 总线必配 extraBufferCapacity = 64 + BufferOverflow.DROP_OLDEST（顺带防慢消费者卡死全局总线）！",
    code: "MutableSharedFlow(replay = 0, extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)"
  },
  {
    id: "eb-4",
    category: "事件总线",
    question: "为什么 A 页面用了 repeatOnLifecycle(STARTED) 听普通事件，跳去 B 页面后 B 发普通事件 A 收不到？",
    answer: "A 跳去 B 时进入 onStop（状态降为 CREATED），repeatOnLifecycle(STARTED) 会立刻把收集协程取消（暂时退订）。此时 B 发 replay=0 的普通事件，无活跃订阅者直接丢弃。",
    tip: "口诀：后台也要收事件刷新 → 放 ViewModel(viewModelScope) 里收事件并更新 StateFlow，UI 只管 collectAsStateWithLifecycle()！",
    code: "viewModelScope.launch { FlowEventBus.observe<Event>().collect { _state.update { ... } } }"
  },
  {
    id: "eb-5",
    category: "事件总线",
    question: "为什么销毁粘性事件不能按 Class 粗暴删除？怎么精准删除？",
    answer: "如果 B 刚消费完 event1 准备按 Class 删，恰好后台线程在 1ms 内新发了 event2，按 Class 删会把新的 event2 误删掉！",
    tip: "口诀：用 ConcurrentHashMap 的原子双参方法 remove(event::class.java, event)，只有当前缓存正好是刚消费的实例才删！",
    code: "stickyEvents.remove(event::class.java, event)"
  },
  {
    id: "eb-6",
    category: "事件总线",
    question: "多模块/跨进程通信怎么选型？（状态 / 全局通知 / 单次延迟任务 / 历史必看 / 跨进程）",
    answer: "1. 共享最新状态（蓝牙/登录态）→ Repository 的 StateFlow；\n2. 实时跨多层通知（401）→ FlowEventBus(replay=0)；\n3. 1对1延迟阅后即焚 → Channel；\n4. 多人必看历史多条 → 数据库(Room) + 各自已读游标(Offset)；\n5. 跨进程 → AIDL / ContentProvider。",
    tip: "口诀：事件总线解决不了“谁是最后一个读者”，多人历史必看一定要走数据库 + 游标！",
    code: ""
  },

  // ==================== 二、Flow 三剑客（6张） ====================
  {
    id: "flow-1",
    category: "Flow三剑客",
    question: "StateFlow、SharedFlow、Channel 一句话大白话区别？",
    answer: "• StateFlow = 电子屏（有初始值、1对多、自动 equals 去重、跳帧保留最新值）\n• SharedFlow = 大喇叭（无初始值、1对多广播、不去重）\n• Channel = 64格快递柜（1对1单播、不丢消息、不去重、阅后即焚）",
    tip: "口诀：屏幕显示用 StateFlow，一次性 Toast/跳转用 Channel，全局 1 对多广播用 SharedFlow！",
    code: ""
  },
  {
    id: "flow-2",
    category: "Flow三剑客",
    question: "为什么往 StateFlow 里存 MutableList 原地 add() 界面不刷新？多线程改值为什么要用 update {}？",
    answer: "1. 原地 add() 还是同一个对象，新旧引用 equals 永远为 true，StateFlow 认为没变直接去重跳过！必须用不可变 List（oldList + item）造新对象。\n2. 多线程直接 _state.value = _state.value.copy(...) 会互相覆盖丢更新；update {} 底层是 CAS 自旋，冲突自动拿最新值重算！",
    tip: "口诀：StateFlow 两条铁律 —— 不可变对象 + 永远用 _state.update { it.copy(...) }！",
    code: "_items.update { oldList -> oldList + \"香蕉\" }"
  },
  {
    id: "flow-3",
    category: "Flow三剑客",
    question: "stateIn(WhileSubscribed(5_000)) 的作用、配套要求和 2 大缺点是什么？",
    answer: "作用：把持续冷流（Room/GPS/蓝牙）变成热流 StateFlow，退后台 5 秒自动关上游省电，旋转屏幕(0.1秒)不断连。\n配套：UI 必须用 collectAsStateWithLifecycle()，否则退后台不退订省电失效！\n缺点：只读不能直接 .value= 改值；严禁包一次性 HTTP 接口（退后台超5秒回来会重复请求）！",
    tip: "口诀：一锤子买卖手写 MutableStateFlow；持续水龙头用 stateIn(WhileSubscribed(5_000))，且必须写成 ViewModel 的 val 属性！",
    code: "val loc = repo.observeGps().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)"
  },
  {
    id: "flow-4",
    category: "Flow三剑客",
    question: "Channel 的 2 颗经典炸弹是什么？（默认容量 & consumeAsFlow）",
    answer: "炸弹 1：Channel<T>() 默认容量是 0（RENDEZVOUS），没人收时 send() 会直接卡死！99% 场景必须写 Channel(Channel.BUFFERED)（64 格）。\n炸弹 2：consumeAsFlow() 是一次性锁，旋转屏幕/切后台回来第 2 次 collect 直接崩溃！必须用 receiveAsFlow()！",
    tip: "口诀：Channel 黄金搭配 = Channel<E>(Channel.BUFFERED) + receiveAsFlow() + Main.immediate！",
    code: "private val _effect = Channel<UiEffect>(Channel.BUFFERED)\nval effect = _effect.receiveAsFlow()"
  },
  {
    id: "flow-5",
    category: "Flow三剑客",
    question: "为什么串口/蓝牙高频分包（一帧都不能丢）严禁用 StateFlow？",
    answer: "StateFlow 天生会【跳帧合并（Conflation）】——只保留最新 1 个值。硬件 1ms 内连发 AA、BB、CC，下游来不及收就会直接跳过 AA、BB 只收到 CC，导致协议拆包报废！",
    tip: "口诀：展示最新画面（进度/温度）用 StateFlow；每帧都不能丢（串口分包/指令）用 Channel(BUFFERED) 或带缓冲 SharedFlow！",
    code: ""
  },
  {
    id: "flow-6",
    category: "Flow三剑客",
    question: "callbackFlow 改造老回调监听器的 2 条铁律是什么？",
    answer: "1. 硬件回调里用非挂起的 trySend(data)，别用 send()；\n2. 结尾必须写 awaitClose { unregister() } —— 不写会立刻结束收不到数据，写了既保活流又在页面销毁时自动反注册防泄漏！",
    tip: "口诀：callbackFlow 底层就是 Channel，忘写 awaitClose 会直接抛 IllegalStateException 提醒你！",
    code: "callbackFlow {\n  val l = Listener { trySend(it) }\n  mgr.register(l)\n  awaitClose { mgr.unregister(l) }\n}"
  },

  // ==================== 三、操作符大白话（6张） ====================
  {
    id: "op-1",
    category: "操作符",
    question: "flowOn 和 catch 的作用域有什么共同铁律？想连下游 renderUi 异常也抓住怎么办？",
    answer: "两者都是分水岭：【只管自己头顶上的上游代码，完全不管脚底下的代码】！\n想让 catch 连 renderUi() 异常也兜底：把 renderUi() 挪到 catch 上面的 onEach {} 里，末尾用 launchIn(viewModelScope) 或空 collect()。",
    tip: "口诀：flowOn / catch 永远只往上扫！且 catch 天生放行 CancellationException，绝不造僵尸协程。",
    code: "repo.flow.onEach { renderUi(it) }.catch { showError(it) }.launchIn(viewModelScope)"
  },
  {
    id: "op-2",
    category: "操作符",
    question: "transform 和 map 有什么本质区别？说出 2 个非用 transform 不可的真实场景。",
    answer: "map 是死板工人（严格 1 进 1 出）；transform 把 emit() 交给你（1 进 0、1 或 N 出）。\n真实场景：① 搜索词进来先 emit(Loading)，查完再 emit(Success)（1进2出）；② 串口拆包（半包吐 0 帧，粘包吐多帧）。",
    tip: "口诀：map 和 filter 底层都是用 transform 写出来的，需要“1 进多出”或“过滤+转换一步到位”就找 transform！",
    code: "serialFlow.transform { chunk -> assembler.append(chunk).forEach { emit(parse(it)) } }"
  },
  {
    id: "op-3",
    category: "操作符",
    question: "搜索框联想、高频压力波形降频、提交订单防连点，分别用哪个限流操作符？",
    answer: "• 搜索框联想（等停手 + 取消旧请求）→ debounce(300) + flatMapLatest\n• 高频压力波形（每秒100帧降到每100ms抽1帧）→ sample(100)\n• 提交/支付按钮防连点（立刻认第1次，冷却期无视）→ throttleFirst / 防重入互斥",
    tip: "口诀：搜索“喜新厌旧”(debounce+flatMapLatest)；支付“认旧拒新”(throttleFirst/互斥)；波形“定时瞄一眼”(sample)！",
    code: ""
  },
  {
    id: "op-4",
    category: "操作符",
    question: "flatMapConcat、flatMapMerge、flatMapLatest 三兄弟区别？",
    answer: "• flatMapConcat：单车道排队串行，严格保序（适合顺序硬件初始化指令）；\n• flatMapMerge：多车道并发跑，谁先回先出谁，极快不保序（适合批量并发查多设备）；\n• flatMapLatest：喜新厌旧，新值一来立刻 cancel 旧子流（搜索/切 Tab，严禁用于写操作！）。",
    tip: "口诀：看后缀 —— Concat 排队，Merge 并发，Latest 掐旧留新！",
    code: ""
  },
  {
    id: "op-5",
    category: "操作符",
    question: "zip、combine、merge 三兄弟区别？手机号+验证码控制按钮高亮选哪个？",
    answer: "• zip：拉链 1 对 1 配对，短板决定总数（并发拼两个接口）；\n• combine：任意一边变，立刻拿另一边最新值重算（表单校验、多条件筛选）；\n• merge：同类型多河汇入一条河，不组装原样透传（串口+蓝牙事件汇总）。",
    tip: "口诀：手机号 + 验证码任意改一个都要重算按钮高亮 → 必须选 combine！",
    code: "combine(phoneFlow, codeFlow) { p, c -> p.length == 11 && c.length == 6 }"
  },
  {
    id: "op-6",
    category: "操作符",
    question: "asFlow() 取消陷阱是什么？连写 buffer + flowOn + conflate 底层会建 3 个 Channel 吗？",
    answer: "1. (1..100000).asFlow() 为了极致性能默认跳过取消检查，collect 里 cancel() 会跑完才停，加 .cancellable() 即可修复。\n2. 不会建 3 个 Channel！通过【操作符融合（FusibleFlow.fuse()）】自动融合成 1 个 Channel！",
    tip: "口诀：flow {} 自带 SafeCollector 检查取消；asFlow() 密集循环要手动补 .cancellable()！",
    code: "(1..100000).asFlow().cancellable()"
  },

  // ==================== 四、协程底层与三剑客源码（6张） ====================
  {
    id: "cor-1",
    category: "协程底层",
    question: "协程在主线程 delay(2000) 为什么不会卡死 ANR？普通函数加 suspend 会挂起吗？",
    answer: "1. 编译器把 suspend 函数改造成【状态机(label 分段) + 回调(Continuation)】。遇到 delay 时记下 label 并直接 return COROUTINE_SUSPENDED 释放主线程！时间到了再通过 Handler 回调跳进下一段恢复。\n2. 普通算术函数加 suspend 不会挂起！外层加 suspend 只是“通行证”，用来把 Continuation 接力棒传给底层真正挂起的函数。",
    tip: "口诀：挂起 = 留电话(Continuation) + return 解放主线程；suspend = 传递接力棒的通行证！",
    code: ""
  },
  {
    id: "cor-2",
    category: "协程底层",
    question: "Job vs SupervisorJob 的本质区别？为什么不能吞掉 CancellationException？",
    answer: "1. 普通 Job 是连坐部（1 个子协程崩 → 炸毁父和所有兄弟）；SupervisorJob 是独立部（子崩只自己挂，不连累父和兄弟，viewModelScope 默认用它）。\n2. CancellationException 是“下班停工铃声”！若被 catch(Exception) 或 runCatching 吞掉：while 轮询变 0ms CPU 100% 死循环，普通代码关页后继续瞎跑乱弹窗！",
    tip: "口诀：协程里写宽泛 try-catch，第一行永远放行 catch (ce: CancellationException) { throw ce }！",
    code: "catch (ce: CancellationException) { throw ce }"
  },
  {
    id: "cor-3",
    category: "协程底层",
    question: "Dispatchers.Main vs Main.immediate 区别？为什么 Default 和 IO 共享线程池？",
    answer: "1. Main 哪怕已在主线程也会 handler.post 排到队尾(1→3→2)；Main.immediate 发现已在主线程就原地同步直跑(1→2→3)，零排队延迟。\n2. Default(CPU核数) 与 IO(64) 共享同一个 CoroutineScheduler 线程池：从 Default 切 IO 时可直接复用同一根物理线程，省掉昂贵的线程切换和缓存失效开销！",
    tip: "口诀：串行单线程写文件/串口不用加锁，直接用 Dispatchers.IO.limitedParallelism(1)！",
    code: "val serialDispatcher = Dispatchers.IO.limitedParallelism(1)"
  },
  {
    id: "cor-4",
    category: "协程底层",
    question: "为什么 Kotlin Flow 不需要像 RxJava 那样搞复杂的 Flowable 背压协议？",
    answer: "因为 Flow 的 emit() 和 collect() 天生都是 suspend 挂起函数！下游消费慢时，上游调 emit() 会自然挂起等它消化完才生产下一条，零协议成本天生自带背压。",
    tip: "口诀：RxJava 没有 suspend 只能靠 request(n) 协议；Flow 靠 suspend 天生背压，且冷流不 collect 不占资源防泄漏！",
    code: ""
  },
  {
    id: "cor-5",
    category: "协程底层",
    question: "flow {}、channelFlow {}、callbackFlow {} 怎么选？在 flow {} 里跨协程 emit 会怎样？",
    answer: "• flow {}：最轻量无 Channel，单协程顺序 emit；在里面 withContext 切线程或 launch 跨协程 emit 会被 SafeCollector 拦截直接抛 IllegalStateException！\n• channelFlow {}：自带 Channel，允许内部多个 launch 并发 send。\n• callbackFlow {}：channelFlow 子类，强制 awaitClose，专改传统监听器。",
    tip: "口诀：单协程顺序用 flow，多协程并发用 channelFlow，老式监听器用 callbackFlow！",
    code: ""
  },
  {
    id: "cor-6",
    category: "协程底层",
    question: "StateFlowImpl 底层是包了 SharedFlowImpl(replay=1) 吗？为什么它更新永远不挂起？",
    answer: "不是！SharedFlowImpl 用环形数组 Object[] buffer；而 StateFlowImpl 没有数组，只有唯一原子字段 _state + 奇偶版本号 sequence！更新时直接覆盖最新值不排队，并发写入自然跳帧合并，所以永远不会挂起且更快！",
    tip: "口诀：SharedFlow = 环形数组(锁内写、锁外唤醒)；StateFlow = 单原子槽位 + 奇偶版本号自旋；Channel = 32格分段链表！",
    code: ""
  }
];
