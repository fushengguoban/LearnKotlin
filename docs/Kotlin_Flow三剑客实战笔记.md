# Kotlin Flow 三剑客（StateFlow / SharedFlow / Channel）实战笔记

---

## 一、先分清：冷流 vs 热流

- **冷流（`flow { ... }`）= 点播电影**：没人 `collect` 就不干活；每多 1 个订阅者，就从头重新执行一遍（如 Room 查询、网络请求、硬件传感器冷流）。
- **热流 / 热管道（`StateFlow`、`SharedFlow`、`Channel`）= 直播 / 快递柜**：不管有没有人在收集，发射端随时可以发数据。

---

## 二、三剑客全景对比（核心性格一眼看清）

| 维度 | `StateFlow`（电子屏） | `SharedFlow`（大喇叭） | `Channel`（快递柜） |
| :--- | :--- | :--- | :--- |
| **传播模式** | **1 对多**（共享最新状态） | **1 对多**（广播给所有活跃订阅者） | **1 对 1（单播）**（一条消息只被 1 个消费者取走） |
| **初始值** | **必须有** | 无 | 无 |
| **历史缓存** | 固定 `replay = 1`（永远保留最新值） | 可自由配置 `replay = 0..N` | 靠容量 `capacity` 缓存，**消费即出队销毁** |
| **相同值去重** | **自动去重**（`equals` 相等不通知） | **不去重** | **不去重** |
| **无人订阅时发消息** | 覆盖为最新值，不丢 | `replay = 0` 时直接丢弃 | **暂存队列，绝不丢**（等消费者来取） |
| **典型 Android 场景** | UI 状态（`UiState`）、蓝牙/登录态 | 全局事件总线（`FlowEventBus`） | 页面内一次性副作用（Toast、弹窗、跳转）、硬件分包队列 |

---

## 三、基础三步用法速查

### 1. `StateFlow`（界面状态）
```kotlin
// 1. 创建（私有可变 + 公开只读，必须给初始值）
private val _count = MutableStateFlow(0)
val count: StateFlow<Int> = _count.asStateFlow()

// 2. 更新（推荐原子 CAS 方法 update）
fun addOne() { _count.update { it + 1 } }

// 3. Compose 收集（推荐带生命周期感知）
val number by viewModel.count.collectStateWithLifecycle()
```

### 2. `SharedFlow`（1 对多广播）
```kotlin
// 1. 创建（无需初始值；若用 tryEmit 必须配 extraBufferCapacity）
private val _events = MutableSharedFlow<AppEvent>(
    replay = 0,
    extraBufferCapacity = 64,
    onBufferOverflow = BufferOverflow.DROP_OLDEST
)
val events: SharedFlow<AppEvent> = _events.asSharedFlow()

// 2. 发射
viewModelScope.launch { _events.emit(event) } // 或 _events.tryEmit(event)

// 3. 收集
LaunchedEffect(Unit) {
    events.collect { event -> /* 处理广播 */ }
}
```

### 3. `Channel`（1 对 1 一次性副作用，阅后即焚）
```kotlin
// 1. 创建（99% 场景选 Channel.BUFFERED，默认 64 格）
private val _effect = Channel<UiEffect>(Channel.BUFFERED)
// ⚠️ 必须用 receiveAsFlow()，严禁用 consumeAsFlow()（页面重建二次收集会崩溃！）
val effect: Flow<UiEffect> = _effect.receiveAsFlow()

// 2. 发送
viewModelScope.launch { _effect.send(UiEffect.ShowToast("操作成功")) }

// 3. 收集（配合 Dispatchers.Main.immediate 消除切换后台毫秒级丢事件间隙）
LaunchedEffect(viewModel.effect, lifecycleOwner) {
    lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
        withContext(Dispatchers.Main.immediate) {
            viewModel.effect.collect { /* 弹 Toast / 跳转 */ }
        }
    }
}
```

---

## 四、中级核心 1：`stateIn` + `SharingStarted.WhileSubscribed(5_000)`

### 1. 底层原理
`stateIn` 在 `viewModelScope` 中启动一个管家协程，持续监听 `StateFlow.subscriptionCount`（当前活跃订阅人数）：
- **人数 `0 → 1`**：发出 `START`，启动上游冷流并持续灌入 `StateFlow`；
- **人数 `1 → 0`**：先 `delay(5_000)` 等 5 秒：
  - 5 秒内未恢复（切后台）→ 发出 `STOP`，自动取消上游冷流省电；
  - 5 秒内恢复（旋转屏幕仅 ~50ms）→ 取消倒计时，**上游不断连，无缝衔接**！

### 2. 传统手写 `MutableStateFlow` vs `stateIn` 优缺点对比

| 对比维度 | 手写 `MutableStateFlow` | `stateIn(WhileSubscribed(5_000))` |
| :--- | :--- | :--- |
| **核心优点** | 读写自由，随时可 `_state.value = ...` 手动修改/清空；心智直观，不会误触发重复网络请求 | 代码极简，**省掉所有手动 `Job` 和 `ON_START`/`ON_STOP` 生命周期逻辑**；自动省电 + 抗旋转断连 + 多订阅者不互踢 |
| **核心缺点** | 接持续性冷流（GPS、蓝牙、Room）时需手动管启停，极易漏关耗电或旋转断连 | 1. **只读**，不能直接 `.value = ...` 改值；<br>2. **不能直接包一次性 HTTP 接口**；<br>3. **强依赖 UI 使用 `collectAsStateWithLifecycle()`** |
| **适用场景** | **一锤子买卖**：一次性接口请求、表单输入、按钮状态 | **持续流水的水龙头**：Room 数据库、GPS、蓝牙硬件、WebSocket、多流 `combine` |

### 3. `stateIn` 四大必避反面案例
1. **❌ 写在 `fun` 函数里**：Compose 每次重组都会新建一个 `StateFlow` 和协程导致泄漏 → **✅ 必须定义为 `ViewModel` 的 `val` 属性**。
2. **❌ UI 偷懒用普通 `collectAsState()`**：退后台不会退订，`subscriptionCount` 恒为 1，省电机制失效 → **✅ 必须配 `collectAsStateWithLifecycle()`**。
3. **❌ 一次性 HTTP 接口套用 `WhileSubscribed(5_000)`**：切后台超过 5 秒再回来会**重复调一次服务器** → **✅ 一次性接口用 `SharingStarted.Lazily` 或传统 `MutableStateFlow`**。
4. **❌ 忘了填 `5_000`（默认 `0`）**：旋转屏幕瞬间断开重连导致界面闪烁 → **✅ 统一写 `WhileSubscribed(5_000)`**。

---

## 五、中级核心 2：`combine` + `debounce` + `flatMapLatest`

### 1. `combine`（多条件自动联动，告别手动 `refreshList()`）
```kotlin
private val _keyword = MutableStateFlow("")
private val _onlyOnline = MutableStateFlow(false)

val displayList: StateFlow<List<Device>> = combine(
    _keyword,
    _onlyOnline,
    repo.observeAllDevices()
) { keyword, onlyOnline, list ->
    list.filter { it.name.contains(keyword) && (!onlyOnline || it.isOnline) }
}.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
```
> 提示：`combine` 原生最多传 5 个流，筛选条件超过 5 个时，将相关小条件封装成一个 `FilterParams` data class。

### 2. `debounce` + `flatMapLatest`（搜索防抖 + 防旧请求反杀）
```kotlin
@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
val searchResult: StateFlow<List<String>> = _keyword
    .debounce(300)              // 停手 300ms 再发请求
    .distinctUntilChanged()     // 词没变不重复查
    .flatMapLatest { keyword -> // 新词一来，自动 cancel 上一个未返回的旧请求！
        flow { emit(if (keyword.isBlank()) emptyList() else api.search(keyword)) }
    }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
```

### 3. 避坑禁区：喜新厌旧 vs 认旧拒新
- **搜索 / 筛选 / 切 Tab（只读查询）**：喜新厌旧 → **`debounce + flatMapLatest`**（停旧发新）；
- **提交表单 / 支付扣款（写操作）**：**严禁用 `flatMapLatest`**（会导致重复提交/扣款）！必须用**防重入互斥**（认旧拒新：旧任务未结束时直接忽略新点击）。

---

## 六、中级核心 3：`StateFlow` 底层两大真相

### 1. 跳帧合并（Conflation）
`StateFlow` 永远只保留最新值。若生产者极快连续发送 `"AA" -> "BB" -> "CC"`，消费者可能直接跳过中间值只收到 `"CC"`。
- **结论**：UI 画面展示（进度条、温度）跳帧更流畅，用 `StateFlow`；**蓝牙串口分包、逐条日志、协议指令等“一帧都不能丢”的数据，严禁用 `StateFlow`，必须用 `Channel(Channel.BUFFERED)` 或带缓冲的 `SharedFlow`**。

### 2. 多线程并发必须用 `.update {}` + 不可变集合
- ❌ `_uiState.value = _uiState.value.copy(...)`：多线程并行返回时会互相覆盖丢更新。
- ✅ `_uiState.update { it.copy(...) }`：底层基于 **CAS 自旋（`compareAndSet`）**，冲突时自动拿最新值重算，线程安全。
- ❌ 严禁在 `StateFlow` 中存放 `MutableList` 并原地 `.add()`（新旧引用相同，`equals == true` 被去重导致 UI 不刷新）→ ✅ 使用不可变 `List` 生成新对象（`it.items + newItem`）。

---

## 七、中级核心 4：`Channel` 四种容量 & `callbackFlow`

### 1. `Channel` 四种容量规格
- `Channel.RENDEZVOUS`（**默认，容量 0**）：一手交钱一手交货，没人收时 `send` 直接挂起卡死（**平时不要留空**）。
- `Channel.BUFFERED`（**最常用，默认 64 格**）：带缓冲队列，适合 `UiEffect`、硬件分包。
- `Channel.CONFLATED`（容量 1，覆盖旧值）：只保留最新 1 条未消费消息。
- `Channel.UNLIMITED`（无限容量）：永不挂起，高频生产有 OOM 风险。

### 2. `callbackFlow`（把传统回调监听器改造成现代 Flow，底层就是 `Channel`）
```kotlin
fun observeBleData(): Flow<ByteArray> = callbackFlow {
    val listener = object : BleListener {
        override fun onData(bytes: ByteArray) {
            trySend(bytes) // 非挂起安全发送，不阻塞硬件回调线程
        }
        override fun onDisconnected() { close() }
    }
    bleManager.registerListener(listener)

    // ⭐ 必须写 awaitClose：下游取消收集时自动反注册，彻底防内存泄漏！
    awaitClose {
        bleManager.unregisterListener(listener)
    }
}
```

---

## 八、现代 Android 响应式数据流水线总图

```mermaid
flowchart TD
    A["传统回调 (蓝牙 / GPS / 网络)"] -->|"callbackFlow + trySend + awaitClose"| B["冷流 Flow"]
    B -->|"debounce / combine / flatMapLatest"| C["ViewModel 加工层"]
    C -->|"stateIn(WhileSubscribed(5_000))"| D["StateFlow (电子屏：持久 UI 状态)"]
    C -->|"Channel(BUFFERED) + receiveAsFlow"| E["Flow Effect (快递柜：一次性 Toast/跳转)"]
    C -->|"FlowEventBus (replay = 0)"| F["SharedFlow (大喇叭：全局 1 对多广播)"]
    D -->|"collectStateWithLifecycle"| G["Compose UI"]
    E -->|"repeatOnLifecycle + Main.immediate"| G
    F -->|"viewModelScope / LaunchedEffect"| G
```

### 终极选型一句话口诀
- **屏幕持久状态（电子屏）** → `StateFlow`（一锤子买卖直接手写 `MutableStateFlow` + `.update {}`；持续冷流用 `stateIn(WhileSubscribed(5_000))`）；
- **页面内一次性动作 & 不丢帧分包（快递柜）** → `Channel(Channel.BUFFERED)` + `receiveAsFlow()`；
- **跨模块 1 对多广播（大喇叭）** → `SharedFlow(replay = 0, extraBufferCapacity = 64, DROP_OLDEST)`。
