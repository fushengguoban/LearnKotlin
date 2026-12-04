# Kotlin 协程与 Flow（StateFlow / SharedFlow / Channel）高级底层源码精讲

> 本笔记覆盖 **6 大高级底层专题**，面向中高级 Android 工程师源码理解与面试深挖：
> 1. 协程挂起底层（CPS 状态机 + `Continuation`）
> 2. 结构化并发与异常传播（`Job` / `SupervisorJob` / `CancellationException`）
> 3. 协程调度器与线程切换底层（`DispatchedContinuation` / `HandlerContext` / `CoroutineScheduler`）
> 4. `Flow` 源码级核心（冷流本质 / 上下文保留 / `flowOn` / 背压操作符）
> 5. `StateFlow` 与 `SharedFlow` 源码内部结构（环形数组 / `SharedFlowSlot` / `StateFlow` 版本号自旋）
> 6. `Channel` 分段链表 + `Mutex` 协程锁 + `runTest` 虚拟时间单元测试

---

## 第一章：协程挂起底层 —— CPS 状态机与 `Continuation`

### 1. 本质结论
在 JVM / Android 上，协程**不是**所谓的“轻量级线程”，而是 **Kotlin 编译器在编译期自动生成的「状态机 + 回调（CPS 变换）」**。

### 2. 编译器到底对 `suspend` 函数做了什么？
写下的顺序代码：
```kotlin
suspend fun loadUser() {
    val token = getToken()        // 挂起点 1
    val user = getUserInfo(token) // 挂起点 2
    showUser(user)
}
```
编译后，编译器自动完成 3 件事：
1. 增加隐藏参数 `continuation: Continuation<Unit>`（本质是回调对象）；
2. 生成状态变量 `label = 0`，按挂起点将函数切分为 `case 0`、`case 1`、`case 2`；
3. 将跨挂起点的局部变量（如 `token`）保存为状态机对象的成员变量。

- **挂起（Suspend）**：记下 `sm.label = 1`，直接 **`return COROUTINE_SUSPENDED`** 退出当前函数，**主线程立刻被释放**去处理 UI 绘制与触摸事件，绝不阻塞、绝不 ANR。
- **恢复（Resume）**：后台任务完成后，调用 `sm.resumeWith(result)`，切回目标线程再次进入该函数，因 `sm.label == 1` 直接跳入 `case 1` 继续执行。
- **高频追问**：给普通函数加上 `suspend`（如 `suspend fun add(a: Int, b: Int) = a + b`）会挂起吗？**不会！** 只有内部真正调用了返回 `COROUTINE_SUSPENDED` 的底层挂起函数（如 `delay`、`withContext`、`suspendCancellableCoroutine`）时才会真正挂起。

---

## 第二章：结构化并发与异常传播

### 1. 父子 `Job` 树 3 条铁律
1. **父等子**：父协程必须等所有子协程结束后才进入 `Completed` 状态；
2. **父死子全死**：取消父协程（如 `viewModelScope` 销毁），所有子协程自动级联取消；
3. **子崩连坐（默认 `Job`）**：任意子协程抛出未捕获异常，会向上取消父协程，父协程再取消所有兄弟协程。

### 2. `Job` vs `SupervisorJob`
- **普通 `Job` / `coroutineScope`**：双向传播，一人崩盘全家连坐。
- **`SupervisorJob` / `supervisorScope`**：异常**只向下传递，不向上连坐**。Android 官方 `viewModelScope` 和 `lifecycleScope` 底层默认均为 **`SupervisorJob() + Dispatchers.Main.immediate`**。

### 3. `CancellationException` 绝对不能吞
- 协程取消是**协作式**的，本质是向挂起点抛出 `CancellationException`（正常停工信号，不是业务故障）。
- **吞掉它的两大惨案**：
  1. 在 `while` 轮询中吞掉 → `delay()` 在已取消状态下 **0ms 瞬间抛异常**，变成 CPU 100% 死循环僵尸协程；
  2. 在 `runCatching`（内部 `catch Throwable`）中吞掉 → 页面关闭后，后续代码依然把取消当成“网络失败”继续执行（乱弹 Toast、误报崩溃日志）。
- **高级标配封装**：
  ```kotlin
  inline fun <T> suspendRunCatching(block: () -> T): Result<T> = try {
      Result.success(block())
  } catch (ce: CancellationException) {
      throw ce // 必须原样放行！
  } catch (e: Throwable) {
      Result.failure(e)
  }
  ```

### 4. `try-catch` 抓不住 `launch {}` 的原因
`launch` 只是把任务丢进调度器排班后立刻返回 `Job`，外层 `try` 块瞬间结束；异常是在异步线程跑出并沿 `Job` 树上抛的。必须将 `try-catch` 写在 `launch` **内部**，或在**根协程**挂载 `CoroutineExceptionHandler`。

---

## 第三章：协程调度器与线程切换底层原理

### 1. 切线程总开关：`DispatchedContinuation`
```mermaid
flowchart LR
    A["launch(Dispatchers.IO)"] --> B["创建原始 Continuation 状态机"]
    B --> C["intercepted(): 取 ContinuationInterceptor"]
    C --> D["包装为 DispatchedContinuation<br/>(同时实现 Continuation + Runnable)"]
    D --> E{"isDispatchNeeded()?"}
    E -->|"true"| F["dispatcher.dispatch()<br/>投递给 Handler 或线程池"]
    E -->|"false (如 Main.immediate 已在主线程)"| G["原地直接同步执行"]
```

### 2. `Dispatchers.Main` vs `Dispatchers.Main.immediate`（`HandlerContext` 源码）
- `Dispatchers.Main` 底层就是 Android 的 **`Handler(Looper.getMainLooper())`**，`dispatch()` 直接调 `handler.post(block)`；
- 主线程 `delay(1000)` 底层就是 **`handler.postDelayed(block, 1000)`**，取消时调 `handler.removeCallbacks(block)`；
- **`Main`**：哪怕已经在主线程，依然 `handler.post()` 排到 `MessageQueue` 队尾；
- **`Main.immediate`**：先判断 `Looper.myLooper() == handler.looper`，若已在主线程则 `isDispatchNeeded()` 返回 `false`，**当场同步执行，零排队延迟**。

### 3. `withContext` 的 3 条路径
1. **Context 完全不变**：原地同步执行，零切换；
2. **Dispatcher 没变（只改了 Name 等）**：走 `UndispatchedCoroutine`，不切线程；
3. **Dispatcher 改变（如 `Main` → `IO`）**：构造 `DispatchedCoroutine` 切去 `IO` 执行，主线程立刻挂起释放；`IO` 跑完回调外层 `uCont.intercepted().resumeCancellableWith(res)`，由外层 `HandlerContext` 自动 `handler.post` 送回主线程！

### 4. `Default` 与 `IO` 共享线程池（`CoroutineScheduler`）
- **工作窃取（Work-Stealing）**：每条 Worker 线程拥有无锁本地任务队列，空闲时去“偷”忙线程的任务，极大降低传统 `ThreadPoolExecutor` 的全局队列锁竞争。
- **共享池 + 双账本**：`Default`（CPU 核数上限，`NON_BLOCKING`）与 `IO`（默认 64 上限，`BLOCKING`）共用同一个底层线程池。从 `Default` 切 `withContext(Dispatchers.IO)` 时，**优先复用当前同一根物理线程原地继续执行**，消除操作系统线程切换与 CPU 缓存失效开销。
- **`limitedParallelism(n)`（`LimitedDispatcher`）**：不新建线程池，仅通过任务队列 + 原子计数 `runningWorkers` 限制并发度：
  - `Dispatchers.IO.limitedParallelism(4)`：隔离重型 IO 任务，防饿死正常网络请求；
  - `Dispatchers.IO.limitedParallelism(1)`：天然无锁单线程串行执行器（如串口/单文件串行读写）。

---

## 第四章：`Flow` 源码级核心（冷流、`flowOn` 与背压）

### 1. 冷流为什么极简？—— “俄罗斯套娃”模型
`Flow` 整个底层只有两个极简接口：
```kotlin
public interface Flow<out T> {
    public suspend fun collect(collector: FlowCollector<T>)
}
public fun interface FlowCollector<in T> {
    public suspend fun emit(value: T)
}
```
所有中间操作符（`map`、`filter`、`onEach`）本质都是**装饰器模式（套娃）**：
```kotlin
// map 操作符的真实原理（极简版）：
fun <T, R> Flow<T>.myMap(transform: suspend (T) -> R): Flow<R> = flow {
    // 调用上游 collect，把上游吐出的每个值 transform 后，再 emit 给下游
    this@myMap.collect { value ->
        emit(transform(value))
    }
}
```
没有调用末端操作符 `collect` 之前，只是在层层包对象，**一行代码都不会真正执行**！

### 2. 上下文保留（Context Preservation）与 `SafeCollector`
**严禁在 `flow {}` 内部直接用 `withContext` 切线程后 `emit`**：
```kotlin
// ❌ 运行时直接抛 IllegalStateException: Flow invariant is violated!
flow {
    withContext(Dispatchers.IO) {
        emit(1) // 💥 崩溃！
    }
}
```
- **源码根因**：`flow {}` 内部把下游的 `FlowCollector` 包装成了 **`SafeCollector`**。每次调用 `emit()` 时，`SafeCollector` 都会校验 `currentContext == collectContext`；一旦发现发射线程上下文和下游收集上下文不一致，直接抛异常阻止线程错乱！

### 3. `flowOn` 底层是怎么合法切线程的？—— `ChannelFlow`！
```kotlin
flow {
    emit(loadFromDb()) // 运行在 IO 线程
}
    .map { parse(it) }     // 运行在 IO 线程
    .flowOn(Dispatchers.IO) // ⭐ 分水岭：只影响它【上面】的操作符！
    .collect { render(it) } // 运行在 Main 线程
```
- **源码真相**：`flowOn` 底层创建了一个 **`ChannelFlowOperator`**，把流水线从 `flowOn` 这里一刀切开，分成 **2 个独立协程**，中间架了一座 **`Channel` 桥梁**！
  - **上游协程（跑在 `Dispatchers.IO`）**：执行 `flow {}` + `map {}`，把结果 `send` 进中间的 `Channel`；
  - **下游协程（跑在 `Dispatchers.Main`）**：不断从中间的 `Channel` 里 `receive` 出来，在主线程调用 `collect {}`！
- 既实现了跨线程切换，又严格遵守了 `SafeCollector` 的上下文保留铁律！

### 4. 背压三大操作符源码对比
假设上游每生产 1 条耗时 `100ms`，下游每消费 1 条耗时 `300ms`：

| 操作符 | 底层机制 | 行为与耗时表现 | 适用场景 |
| :--- | :--- | :--- | :--- |
| **默认（无缓冲）** | 上下游在**同一个协程**串行交替 | 生产 100ms → 消费 300ms → 再生产…（每条 **400ms**） | 生产消费都很快的普通流 |
| **`buffer(64)`** | 拆成 2 个协程 + 中间加 **`Channel(64)`** | 上游一口气发进缓冲区，下游慢慢消费（总耗时由慢的一端决定：**300ms/条**） | 提高吞吐量，且**每条都不能丢** |
| **`conflate()`** | 底层就是 **`buffer(Channel.CONFLATED)`** | 缓冲区只有 1 格且后覆盖前，跳过中间来不及消费的旧值 | 进度条、实时股价/温度展示 |
| **`collectLatest {}`** | 新值一来，直接 **`cancel()` 掉上一个未跑完的 `collect` 协程** | 永远只完整执行最后一条数据的消费逻辑 | 搜索结果渲染、UI 动画覆盖 |

---

## 第五章：`StateFlow` 与 `SharedFlow` 源码内部结构

两者都继承自同一个基类 **`AbstractSharedFlow<S : AbstractSharedFlowSlot>`**，由父类统一维护：
- `slots: Array<S?>`：所有活跃订阅者的槽位数组（动态 2 倍扩容）；
- `nCollectors: Int`：当前订阅人数；
- `subscriptionCount`：实时向外暴露订阅人数的 `StateFlow<Int>`（`WhileSubscribed` 靠的就是它！）。

### 1. `SharedFlowImpl` 源码核心（环形数组 + 槽位索引）
- **核心存储**：`buffer: Array<Any?>`（按 2 的幂次自动扩容的**环形缓冲区**），配合 `replayIndex`（重放起点）与 `head`（队尾写入点）。
- **每个订阅者占 1 个 `SharedFlowSlot`**：
  - `index: Long`：记录“我自己已经读到了第几条”；
  - `cont: Continuation<Unit>?`：没有新数据时，把自己挂起存放在这里。
- **发射流程（`emit` / `tryEmit`）**：
  1. 在 `synchronized(this)` 锁内写入环形数组、推进索引；
  2. 遍历 `slots`，把所有 `cont != null` 的挂起订阅者取出（收集到待唤醒数组）；
  3. **在锁外**逐一调用 `cont.resume(Unit)` 唤醒所有订阅者（避免锁内执行用户回调导致死锁！）。
- **为什么 `replay = 0, extraBufferCapacity = 0` 时 `tryEmit` 必失败？**
  `tryEmit` 不允许挂起，若既没有 `replay` 也没有 `extraBufferCapacity`，缓冲区容量为 `0`，无处暂存数据，且有慢消费者时无法立刻交接，只能直接返回 `false` 丢弃！

### 2. `StateFlowImpl` 源码核心（为什么比 `SharedFlow` 更快且永不挂起？）
`StateFlowImpl` **根本没有环形数组**！它的底层极其精炼：
- **核心字段**：
  1. `_state: AtomicRef<Any>`：只存唯一一个最新值（为区分真实 `null` 和未初始化，用内部哨兵对象 `NULL` 替代 `null`）；
  2. `sequence: Int`：全局自增版本号（**偶数 = 空闲，奇数 = 正在更新中**）。
- **每个订阅者占 1 个 `StateFlowSlot`**：内部仅有一个原子状态 `_state: AtomicRef<Any?>`，在 3 种状态间用 CAS 切换：
  - `NONE`（空闲）
  - `PENDING`（有新值待读取，无需挂起）
  - `CancellableContinuation`（正在挂起等待新值）
- **更新流程（`updateState(expectedState, newState)`）**：
  1. 若 `oldState == newState` → **直接返回（自动去重）**；
  2. 更新 `_state = newState`，`sequence` 变为奇数并遍历所有 `StateFlowSlot`：
     - 槽位是 `NONE` → CAS 改成 `PENDING`；
     - 槽位是挂起的 `Continuation` → CAS 改成 `NONE` 并 `resume(Unit)` 唤醒；
  3. **精妙的跳帧合并（Conflation）根因**：若在遍历唤醒期间，另一个线程又写入了新值，发现 `sequence` 是奇数就不阻塞、只把 `sequence += 2` 退出；当前更新线程检查到 `sequence` 变了，就会**原地再循环通知一次最新值**，中间来不及消费的旧值直接被自然覆盖跳过！

---

## 第六章：`Channel` 源码 + `Mutex` 协程锁 + 协程/Flow 单元测试

### 1. `Channel` 源码：`BufferedChannel` 分段链表
现代 `kotlinx.coroutines`（1.7+）彻底重写了 `Channel` 底层（`BufferedChannel`）：
- 不再是传统“每个元素 new 一个链表节点”的双向链表（GC 压力大）；
- 改用 **分段链表（`ChannelSegment`，每段固定容纳 32 个槽位的数组）+ 两个单调递增的原子 64 位索引（`senders` / `receivers`）**；
- 生产者用 CAS 抢 `senders` 编号，消费者用 CAS 抢 `receivers` 编号，在对应 `ChannelSegment` 的槽位上完成无锁交接——高并发下吞吐量极高且几乎零额外内存分配。

### 2. 协程里的互斥锁：为什么用 `Mutex` 而不是 `synchronized`？
```kotlin
// ❌ 编译器直接报错！synchronized 块内禁止调用 suspend 函数，且会死锁/阻塞物理线程！
synchronized(lock) {
    val data = api.fetch() // 编译不通过！
}

// ✅ 协程专属互斥锁 Mutex：拿不到锁时只【挂起协程】，不阻塞物理线程！
private val mutex = Mutex()

suspend fun safeWrite() {
    mutex.withLock {
        val data = api.fetch() // 可安全调用任意挂起函数！
        saveToDisk(data)
    }
}
```
> **⚠️ 注意**：`Mutex` **不是可重入锁**！同一个协程在 `mutex.withLock` 内部再次调用同一个 `mutex.withLock` 会**自己把自己死锁**！

### 3. 高级工程师必备：协程与 Flow 单元测试（`kotlinx-coroutines-test`）
在真实工程里测试 `debounce(300)` 或 `WhileSubscribed(5_000)`，绝不能真的用 `Thread.sleep(5000)` 让单测跑 5 秒！

```kotlin
@Test
fun `测试 WhileSubscribed 5秒超时与防抖`() = runTest {
    // 1. runTest 内置虚拟时钟：delay(5000) 瞬间完成（耗时 < 1ms）！
    val values = mutableListOf<Int>()

    // 2. backgroundScope 专门用来收集无限热流（测试结束自动取消，绝不卡死单测！）
    val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
        viewModel.tempState.collect { values.add(it) }
    }

    // 3. 模拟退后台取消收集
    job.cancel()

    // 4. 虚拟时间推进 4999ms -> 上游传感器还没停！
    advanceTimeBy(4_999)
    runCurrent()
    assertTrue(fakeRepo.isSensorRunning)

    // 5. 再推进 1ms（满 5000ms）-> 上游传感器自动停止！
    advanceTimeBy(1)
    runCurrent()
    assertFalse(fakeRepo.isSensorRunning)
}
```

* **`StandardTestDispatcher`（默认）**：任务入队不立刻执行，需要手动调 `runCurrent()` / `advanceUntilIdle()` / `advanceTimeBy(ms)`，适合**精确验证中间态（如 `isLoading = true → false`）和延时逻辑**。
* **`UnconfinedTestDispatcher`**：像 `Main.immediate` 一样立刻急切执行，适合在单测里快速启动 `StateFlow`/`SharedFlow` 收集器。
* **`backgroundScope`**：单测收集无限热流的唯一正确作用域，测试函数一结束自动回收，彻底告别单测 `After waiting for 10s, the test coroutine is not completing` 报错！
