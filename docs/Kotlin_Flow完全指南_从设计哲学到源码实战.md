# Kotlin Flow 完全指南：从设计哲学、全量知识点到源码实战

> **阅读导引**：本文按“设计哲学 → 构建器 → 全量操作符图谱 → 异常与重试 → 取消陷阱 → 源码与操作符融合 → 热流与三剑客底层 → Android/Compose 工程红黑榜” 8 章完整展开，覆盖中高级 Android 工程师必须掌握的 Kotlin Flow 全部核心知识。

---

## 第 1 章：设计哲学 —— Kotlin 为什么要发明 Flow？

理解一个框架的最好方式，是先问：**在没有 Flow 之前，现有工具哪里不行？**

| 现有方案 | 本质特点 | 致命短板（为什么不够用） |
| :--- | :--- | :--- |
| **`List<T>`** | 一次性返回所有结果 | 必须等 1000 条数据全查完才能返回，内存高、首屏慢，无法表达持续数据流 |
| **`Sequence<T>`** | 同步惰性冷流 | `yield()` 不是 `suspend` 函数，**不能挂起**，一遇到网络/磁盘就会阻塞线程 |
| **`Channel<T>`** | 异步热通道 | 天生是**热的**！只要生产端启动就会一直占着资源，无人消费时极易造成资源与协程泄漏；且是 1 对 1 单播 |
| **`RxJava`** | 异步响应式框架 | 1. 背压极其复杂（被迫拆出 `Observable` 和 `Flowable` + 复杂的 `request(n)` 协议）；<br>2. 手写自定义操作符极其繁琐；<br>3. 无结构化并发，需手动 `CompositeDisposable` 防泄漏 |

### Roman Elizarov（Kotlin 协程之父）给 Flow 定下的 4 大设计基石
1. **天生冷流（Cold Streams）**：`flow { ... }` 只是一张“蓝图”，不调用 `collect` 一行都不执行，没有泄漏隐患。
2. **用 `suspend` 取代复杂的背压协议**：RxJava 需要复杂的响应式流背压协议；而在 Flow 中，`emit()` 和 `collect()` **天生都是挂起函数**——下游消费慢时，上游调 `emit()` 自然挂起等待，**零额外协议成本天然支持背压**！
3. **上下文保留（Context Preservation）**：上游绝对不能偷偷改变下游收集者的执行线程，切线程必须显式通过 `flowOn`。
4. **异常透明性（Exception Transparency）**：上游不能吞掉下游 `collect` 抛出的异常，异常处理必须显式通过 `catch`。

---

## 第 2 章：Flow 的 5 大创建方式与底层差异

| 构建器 | 底层实现 | 是否允许跨协程发射 | 典型使用场景 |
| :--- | :--- | :--- | :--- |
| **`flow { emit(x) }`** | `SafeFlow` + `SafeCollector` | ❌ 严禁跨协程 / 切线程 `emit` | **90% 常规场景**：网络请求、分页加载、本地计算 |
| **`flowOf(1, 2)` / `list.asFlow()`** | 极简循环直接调 `collector.emit` | ❌ | 固定数据、单元测试造假数据（⚠️ 默认不检查取消，见第 5 章） |
| **`channelFlow { send(x) }`** | 内部自带 **`Channel(64)`** | ✅ 允许内部 `launch` 多个子协程并发 `send` | **并发多源生产**：同时起多个协程拉不同接口，谁先回来谁先发 |
| **`callbackFlow { trySend(x); awaitClose {} }`** | `channelFlow` 子类，**强制 `awaitClose`** | ✅ 允许任意回调线程 `trySend` | **改造老式监听器**：蓝牙、串口、GPS 定位、网络状态 `NetworkCallback` |
| **`emptyFlow()`** | 空实现 | — | 无数据时返回占位流，避免判空 |

### 为什么要区分 `flow {}` 和 `channelFlow {}`？
* `flow {}` 极度轻量（**零 `Channel` 内存开销**），但要求单协程串行 `emit`；
* 只有当你**真的需要在构建器内部 `launch` 多个并发子协程一起往外发数据**，或**对接异步回调线程**时，才需要付出一座 `Channel` 的成本去用 `channelFlow` / `callbackFlow`。

```kotlin
// channelFlow 并发生产案例：同时请求 3 台服务器，谁先返回立刻先吐给下游！
fun raceMultiServers(): Flow<String> = channelFlow {
    launch(Dispatchers.IO) { send(fetchServerA()) }
    launch(Dispatchers.IO) { send(fetchServerB()) }
    launch(Dispatchers.IO) { send(fetchServerC()) }
}
```

---

## 第 3 章：全量常用操作符图谱（按业务场景分类）

### 3.1 变换类（Transform）
* **`map` / `mapNotNull`**：一对一映射（`mapNotNull` 自动过滤转换后为 `null` 的项）。
* **`transform`（万能元操作符）**：`map` 和 `filter` 底层都是用它实现的。1 条输入可以 `emit` **0 条、1 条或 N 条**输出：
  ```kotlin
  // 典型用法：发起请求前先发一次 Loading，拿到结果后再发 Success
  queryFlow.transform { keyword ->
      emit(UiState.Loading)
      emit(UiState.Success(api.search(keyword)))
  }
  ```
* **`scan(initial)` / `runningFold(initial)`**：保留每一步的累加中间结果（`fold` 只在流结束后吐最终值，`scan` 每来一条就吐一次当前累计值，适合实时统计总金额/历史日志追加）。

---

### 3.2 过滤与截断类（Filter & Limit）
* **`filter` / `filterNotNull` / `filterIsInstance<T>()`**：按条件、非空、或按强类型过滤（`FlowEventBus` 单流分派核心）。
* **`distinctUntilChanged()` / `distinctUntilChangedBy { it.id }`**（⭐ Compose 性能神器）：
  相邻两条数据相同时自动丢弃，避免无效重组或重复网络请求！
  ```kotlin
  // 比如 UiState 里有 10 个字段，当前组件只关心 userName，避免其他字段变化触发多余逻辑：
  uiStateFlow.map { it.userName }.distinctUntilChanged()
  ```
* **`take(n)` / `takeWhile` / `drop(n)` / `dropWhile`**：
  * `take(3)`：只取前 3 条，取完立刻终止上游！
  * **源码揭秘**：`take(n)` 计数满后，会主动抛出一个内部私有异常 **`AbortFlowException(owner = this)`** 强行中断上游，然后在自己这一层把属于自己的 `AbortFlowException` 悄悄吞掉，外面看起来就是“正常优雅结束”！

---

### 3.3 时间与限流类（Time & Rate-Limiting）
* **`debounce(300)`（防抖：等停手）**：
  每次来新值就重置 300ms 倒计时，直到用户停手满 300ms 才把最后 1 条放行。
  * **场景**：搜索框输入联想。
* **`sample(500)`（定时采样：固定帧率抽样）**：
  每隔 500ms 拍一次快照，只吐出这 500ms 窗口内最新的那 1 条（没新数据就不吐）。
  * **场景**：蓝牙/串口高频上报传感器波形（硬件 1 秒推 100 次，UI 每 100ms 刷新 1 次就够丝滑，用 `sample(100)` 极致降频省 CPU！）。
* **`timeout(5.seconds)`**：两条数据间隔超过 5 秒未到达，自动抛出 `TimeoutCancellationException`，可配合 `.catch {}` 转成“硬件无响应超时”。
* **生产高频补充：手写 `throttleFirst`（节流防连点：认第 1 次，忽略后续）**：
  官方 Flow 未内置 `throttleFirst`，5 行即可自己写一个：
  ```kotlin
  fun <T> Flow<T>.throttleFirst(windowMs: Long): Flow<T> = flow {
      var lastEmitTime = 0L
      collect { value ->
          val now = System.currentTimeMillis()
          if (now - lastEmitTime >= windowMs) {
              lastEmitTime = now
              emit(value)
          }
      }
  }
  ```

---

### 3.4 扁平化 / 展平类（Flattening —— 面试必考三兄弟）

当上游吐出的每个值 `x`，都需要去开启一条新的子 `Flow`（如根据 `userId` 去查用户订单流）时使用：

| 操作符 | 行为机制 | 是否保序 | 是否取消旧子流 | 典型场景 |
| :--- | :--- | :--- | :--- | :--- |
| **`flatMapConcat`** | **严格串行**：等第 1 个子流完全结束，才收集第 2 个 | ✅ 严格保序 | ❌ | 必须按顺序执行的分步任务、顺序下载 |
| **`flatMapMerge(concurrency = 16)`** | **并发合并**：最多同时跑 16 个子流，谁先吐数据谁先出 | ❌ 不保序 | ❌ | 批量并发查询多个详情、提速聚合 |
| **`flatMapLatest`** | **喜新厌旧**：新值一来，立刻 `cancel()` 上一个未完成的子流 | 只保留最新 | ✅ 强制取消 | **搜索框、切换分类 Tab**（严禁用于支付/提交！） |

---

### 3.5 多流组合类（Combining —— 面试必考三兄弟）

| 操作符 | 组合规则 | 触发时机 | 结束时机 | 典型场景 |
| :--- | :--- | :--- | :--- | :--- |
| **`zip`** | **1 对 1 严格配对**（第 1 条配第 1 条，第 2 条配第 2 条） | 两边都来齐新数据才吐 1 次 | **任一条流结束就整体结束**（木桶效应） | 两个并发接口数据 1 对 1 组装 |
| **`combine`** | **最新值实时联动**（拿 A 最新值 + B 最新值） | 首次需两边各来 1 条；之后**任意一边更新立刻重算** | 所有流都结束才结束 | **多条件筛选（搜索词 + 开关 + 列表）**、合并多个 `StateFlow` |
| **`merge`** | **多河汇入一条河**（不组装，要求同类型） | 任意一条流来数据立刻原样吐出 | 所有流都结束才结束 | 多源事件汇总（蓝牙事件 + 串口事件 + 模拟事件） |

---

### 3.6 生命周期钩子与末端操作符

* **中间钩子**：
  * **`onStart { emit(Loading) }`** ：收集刚开始、上游还没跑之前执行（常用来抢先发 Loading 状态）；
  * **`onEach { Log.d(...) }`** ：副作用偷看（打日志、存缓存），原样把数据传给下游；
  * **`onEmpty { emit(Default) }`** ：上游 0 条数据正常结束时兜底；
  * **`onCompletion { cause -> ... }`** ：类似 `finally`，无论正常结束（`cause == null`）、异常结束还是取消都会执行（**只观察不吞异常！**）。
* **末端操作符（真正扣动扳机启动冷流）**：
  * 持续收集：`collect`、`collectIndexed`、`collectLatest`、`launchIn(scope)`（`flow.onEach { ... }.launchIn(viewModelScope)` 等价于 `viewModelScope.launch { flow.collect { ... } }`，少一层缩进）；
  * 取值聚合：`first()` / `firstOrNull()`、`single()`、`last()`、`toList()`、`reduce()`、`fold()`、`count()`。

---

## 第 4 章：异常透明性（Exception Transparency）与指数退避重试

### 1. 为什么不能在 `flow {}` 里 `try { emit() } catch (e: Exception)`？
```kotlin
// ❌ 违反异常透明性！
flow {
    try {
        emit(1)
    } catch (e: Exception) {
        // 💥 如果下游 collect {} 抛出了异常，会被这里错误捕获！
        emit(-1) // SafeCollector 会直接抛 IllegalStateException 阻止你继续发射！
    }
}.collect {
    throw RuntimeException("UI 渲染崩了")
}
```
* **设计原因**：下游 `collect` 的异常必须直接暴露给下游调用者，上游绝不允许把下游的异常偷偷吃掉假装无事发生！

### 2. 正确捕获方式：`catch {}`（只抓它【上面】的异常！）
和 `flowOn` 一样，**`catch` 只负责它头顶上的上游异常，管不到它脚底下的 `collect` 异常**！
* **高级声明式技巧**（把消费逻辑移到 `onEach` 里，让 `catch` 统一兜底）：
  ```kotlin
  repo.observeData()
      .onEach { data -> updateUi(data) } // 放在 catch 上面！
      .catch { e -> showError(e) }       // 上游 + updateUi 的异常全部统一收口！（且自动放行 CancellationException）
      .launchIn(viewModelScope)
  ```
  > **源码加分点**：`catch {}` 内部**天生不会拦截 `CancellationException`**，绝对安全，不会制造僵尸协程！

### 3. 生产级实战：`retryWhen` 实现指数退避重试
```kotlin
repo.fetchWithFlow()
    .retryWhen { cause, attempt ->
        // 只对网络 IO 异常重试，最多 3 次；业务异常(如 401/400)直接失败不重试！
        if (cause is IOException && attempt < 3) {
            val delayMs = (1000L * (1 shl attempt.toInt())) // 1秒 -> 2秒 -> 4秒 指数退避
            delay(delayMs)
            true // 返回 true 表示重新订阅上游再试一次
        } else {
            false
        }
    }
    .catch { e -> handleFinalError(e) }
```

---

## 第 5 章：取消机制与 `asFlow()` 隐藏陷阱

### 为什么 `flow {}` 能取消，而 `(1..5).asFlow()` 居然取消不了？
```kotlin
// 场景 A：flow {} 构建器 —— ✅ 每次 emit 自动检查取消！
flow {
    for (i in 1..5) emit(i)
}.collect {
    if (it == 3) cancel() // 第 4 次 emit 时立刻抛出 CancellationException 停下！
}

// 场景 B：asFlow() / flowOf() —— ❌ 为了极致性能，默认跳过取消检查！
(1..5).asFlow().collect {
    if (it == 3) cancel() // 💥 4 和 5 竟然还是会全部跑完！
}
```
* **源码揭秘**：`flow {}` 底层包了 `SafeCollector`，每次 `emit` 都会调用 `currentContext.ensureActive()`；而 `(1..5).asFlow()` 直接裸循环调用 `collector.emit(element)`，跳过检查以换取 CPU 密集循环的极致速度。
* **解法**：若需对 `asFlow()` 等密集非挂起流随时响应取消，加上 **`.cancellable()`** 即可！

---

## 第 6 章：调度、背压与「操作符融合（Operator Fusion）」底层揭秘

### 1. `SafeCollector` 怎么守住上下文保留铁律？
每次调用 `emit(value)` 时，`SafeCollector` 取出当前挂起点的 `coroutineContext`，与下游 `collect` 时保存的 `collectContext` 做比对：
* 若两者不同，校验 `Job` 树和 `Dispatcher` 是否合法；
* 一旦发现你在 `flow {}` 里私自 `withContext(Dispatchers.IO)` 切了线程，立刻抛出 `IllegalStateException: Flow invariant is violated`。

### 2. `flowOn` 与 `buffer` 的本质：`ChannelFlowOperator`
`flowOn`、 `buffer`、 `conflate` 底层全都继承自 **`ChannelFlow`**，它们共同做的事就是：
**把流水线切成两个协程，中间架起一座 `Channel` 桥梁**。

### 3. 高级面试惊艳点：操作符融合（`FusibleFlow.fuse()`）
假设你写了一连串操作符：
```kotlin
myFlow
    .buffer(32)
    .flowOn(Dispatchers.IO)
    .buffer(64)
    .conflate()
```
**面试官问：这里底层会创建 4 个 `Channel` 和 4 个协程吗？**
**答案：不会！只会创建 1 个 `Channel`！**
* **源码原理**：所有基于 `ChannelFlow` 的操作符都实现了 **`FusibleFlow`** 接口。当你连续链式调用 `buffer` / `conflate` / `flowOn` 时，它们会自动调用 **`fuse(context, capacity, onBufferOverflow)`** 把上下文、缓冲区容量和溢出策略**合并融合到同一个 `ChannelFlow` 对象里**，彻底避免创建多余的中间 `Channel` 和协程切换！

---

## 第 7 章：冷流转热流与三剑客源码深潜

### 1. `stateIn` vs `shareIn` 对比
* **`stateIn(scope, started, initialValue)`**：冷流 → `StateFlow`（必有初始值、`replay = 1`、自动 `equals` 去重、跳帧合并）。
* **`shareIn(scope, started, replay = 0)`**：冷流 → `SharedFlow`（无初始值、不去重、适合多个订阅者共享同一份昂贵的事件流，如 WebSocket 消息流）。

### 2. `SharedFlowImpl` vs `StateFlowImpl` 底层数据结构对比

```mermaid
flowchart TB
    Parent["AbstractSharedFlow<br/>(统一管理 slots 槽位数组 + subscriptionCount)"]
    Parent --> SF["SharedFlowImpl<br/>• 环形数组 Object[] buffer (2的幂次扩容)<br/>• SharedFlowSlot(index, cont)<br/>• 锁内写缓冲，锁外唤醒 cont<br/>• 支持挂起背压 (SUSPEND)"]
    Parent --> STF["StateFlowImpl<br/>• 无环形数组！仅 AtomicRef _state + 奇偶版本号 sequence<br/>• StateFlowSlot(NONE / PENDING / Continuation 三态 CAS)<br/>• 更新永不挂起，并发写入自然跳帧合并 (Conflation)<br/>• 比 SharedFlow 更快更省内存"]
```

### 3. `Channel` 源码（`BufferedChannel`）
现代 `kotlinx.coroutines` 采用 **分段链表（`ChannelSegment`，每段 32 格数组）+ 两个 64 位单调递增原子索引（`senders` / `receivers`）** 实现高并发无锁交接，彻底取代老版单元素链表节点，大幅降低 GC 压力。

---

## 第 8 章：Android & Compose 工程落地 10 大红黑榜（速查）

| 序号 | ❌ 常见反模式（踩坑写法） | ✅ 高级工程师标准写法 |
| :---: | :--- | :--- |
| 1 | `flow { withContext(IO) { emit(x) } }` | `flow { emit(x) }.flowOn(Dispatchers.IO)` |
| 2 | `val list = _state.value; list.add(x); _state.value = list` | 使用不可变 `List` + `_state.update { it + x }` |
| 3 | `_state.value = _state.value.copy(...)`（多线程丢更新） | `_state.update { it.copy(...) }`（CAS 原子自旋） |
| 4 | 在 `fun getState()` 方法里调用 `.stateIn(...)` | 必须定义为 `ViewModel` 的 `val` 成员变量 |
| 5 | 一次性 HTTP 接口盲目用 `WhileSubscribed(5_000)` | 持续流用 `WhileSubscribed(5_000)`；一次性接口用 `Lazily` 或 `MutableStateFlow` |
| 6 | ViewModel 用了 `WhileSubscribed(5_000)`，UI 却用 `collectAsState()` | UI 必须配套 `collectAsStateWithLifecycle()` |
| 7 | `Channel<T>()` + `consumeAsFlow()` 做 `UiEffect` | `Channel<T>(Channel.BUFFERED)` + `receiveAsFlow()` + `Dispatchers.Main.immediate` |
| 8 | 提交订单/支付按钮用 `flatMapLatest` 防连点 | 查询/搜索用 `debounce + flatMapLatest`；写操作用**防重入互斥**或 `throttleFirst` |
| 9 | `callbackFlow` 忘写 `awaitClose` 或回调里调 `send()` | 回调里用 `trySend()`，结尾必写 `awaitClose { 反注册 }` |
| 10 | 协程里用 `catch (e: Exception)` 或 `runCatching` 吞掉取消 | 必须先 `catch (ce: CancellationException) { throw ce }` 或用 `suspendRunCatching` |
