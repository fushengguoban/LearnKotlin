# Android 事件总线（Event Bus）高级工程师系统笔记

---

## 一、本质与五代方案演进

### 1. 事件总线的本质
事件总线的核心是 **发布-订阅模式（观察者模式） + 全局中介者（单例）**：
- 普通事件总线**并不存“业务数据”**（事件发完即被 GC 回收），它存储的是 **“事件类型 → 订阅者回调”的路由映射表**；
- 数据并没有“飞”去目标页面，而是**发送方借着全局单例的手，直接（或切线程后）调用了接收方提前寄存好的回调函数**。

### 2. 五代方案演进脉络

```mermaid
flowchart LR
    A["1. LocalBroadcastManager<br/>(解决系统广播重/不安全)"] --> B["2. EventBus<br/>(免序列化/注解切线程/APT)"]
    B --> C["3. RxBus<br/>(统一响应式流/操作符/背压)"]
    C --> D["4. LiveDataBus<br/>(首次原生生命周期防泄漏)"]
    D --> E["5. FlowEventBus (SharedFlow)<br/>(生命周期+无倒灌+线程/背压可控)"]
```

| 方案 | 底层实现 | 生命周期感知 | 粘性 / 倒灌 | 线程与背压 | 当时为何是最优解 |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **BroadcastReceiver / LocalBroadcastManager** | Binder(AMS) / 进程内 `Handler` + `HashMap` | 无（手动反注册） | 已废弃 / 不支持 | 仅主线程 | 早期生态空白，官方解决系统广播慢、不安全问题（现已废弃） |
| **EventBus (GreenRobot)** | 反射 / APT 索引 + `ThreadLocal` + `Handler`/线程池 | 无（易泄漏） | 原生支持（易残留） | 5 种 `ThreadMode` | Java + MVP 时代一举解决免序列化传对象、一行注解切线程、跨多层解耦 |
| **RxBus** | RxJava `Subject` / `RxRelay` | 无（需 `CompositeDisposable`） | `BehaviorSubject` | 极强（操作符/背压） | Retrofit + RxJava 盛行期零新增依赖、统一响应式编程范式 |
| **LiveDataBus** | Jetpack `LiveData` | **有**（自动反注册） | 默认粘性（**易倒灌**） | 弱（主线程、`postValue` 高频丢数据） | Jetpack 推 MVVM、去 RxJava 化且 `SharedFlow` 尚未发布的过渡期最优解 |
| **FlowEventBus (`SharedFlow`)** | 环形缓冲数组 + 订阅槽位数组（Slots） | **有**（`repeatOnLifecycle` / `viewModelScope`） | **`replay` 精准可控** | **极强**（协程 `Dispatcher` + 缓冲策略） | **现代 Kotlin + Compose / MVI 首选**，集大成者 |

---

## 二、源码级核心原理

### 1. 双表路由结构与并发安全
手写或剖析事件总线时，内部维护两张并发安全 Map：
- **正向路由表**：`ConcurrentHashMap<Class<*>, CopyOnWriteArrayList<Subscription>>`
  - 作用：发送 `post(event)` 时，以 `event::class.java` 为 Key 快速查出所有订阅者回调列表。
- **反向清理表**：`ConcurrentHashMap<Any, MutableList<Class<*>>>`
  - 作用：反注册 `unregister(subscriber)` 时，快速定位该订阅者注册过哪些事件类型，去正向表精准移除，**避免全表遍历**。

> [!IMPORTANT]
> **为什么正向表的列表要用 `CopyOnWriteArrayList` 而不是普通 `ArrayList`？**
> 事件总线是典型的**读多写少**场景。`post()` 正在遍历列表逐一执行回调时，某个回调内部可能会触发 `register()` 或 `unregister()` 修改集合。普通 `ArrayList` 会直接抛出 `ConcurrentModificationException`；`CopyOnWriteArrayList` 通过**写时复制**机制，保证遍历读与修改写互不干扰。

### 2. 跨线程调度机制
- **传统方案（EventBus）**：主线程 `Handler(Looper.getMainLooper())` + 子线程池 `Executors.newCachedThreadPool()`，根据 `ThreadMode`（`POSTING` / `MAIN` / `BACKGROUND` / `ASYNC`）决定回调执行线程。
- **现代方案（`SharedFlow`）**：直接由协程 `CoroutineDispatcher`（`Dispatchers.Main` / `IO` / `Default`）调度。

### 3. EventBus 源码 3 大黑科技
1. **`ThreadLocal<PostingThreadState>`**：每个线程独享一个发送事件队列，用 `while` 循环顺序分发。既避免了全局重锁竞争，又解决了**回调里嵌套调 `post()`** 时的乱序与递归栈溢出问题。
2. **APT 编译期索引（`SubscriberIndex`）**：EventBus 3.x 将最耗时的“运行时反射扫描当前类及父类全部 `@Subscribe` 方法”提前到编译期生成静态索引类，大幅降低注册耗时（注：实际回调执行仍为 `method.invoke()`）。
3. **事件继承（`eventInheritance = true`）**：发送 `SubEvent` 时递归查找所有父类与接口（缓存于 `eventTypesCache`）并一并派发。隐患：若误订阅 `Any`/`Object`，全 App 所有事件都会砸向该回调。

### 4. `LiveDataBus`“数据倒灌”源码根因
- `LiveData` 维护版本号 `mVersion`（初始 `-1`，每次 `setValue` 自增 `+1`）；
- 每个新注册的 `ObserverWrapper` 维护 `mLastVersion`（初始 `-1`）；
- 分发数据方法 `considerNotify()` 的拦截条件为：
  ```java
  if (observer.mLastVersion >= mVersion) return;
  ```
- **倒灌根因**：之前发过数据（`mVersion = 0`），新页面注册观察者（`mLastVersion = -1`），因 `-1 < 0` 成立未被拦截，立刻收到历史旧数据。
- **传统解法**：反射强行将新 `ObserverWrapper.mLastVersion` 改为等于 `mVersion`（有系统升级失效风险），或用 `UnPeekLiveData` / 事件包装类拦截。
- **`SharedFlow` 根治方案**：默认 `replay = 0`，不缓存历史事件，新订阅者天然只收订阅之后的新事件。

---

## 三、粘性事件与精准销毁

### 1. 原理与风险
- **原理**：额外维护一张缓存表 `ConcurrentHashMap<Class<*>, Any>`（在 `SharedFlow` 中对应 `replay >= 1` 的环形队列）。发送时写入缓存，新订阅者注册瞬间命中缓存则立刻补发。
- **同类型覆盖**：以 `Class` 为 Key 时，连续发两条同类型粘性事件，后者直接覆盖前者（若需保留多条，需改复合 Key `Class + Tag`、拆分事件类或使用 `replay = N` / 队列）。
- **粘性残留**：消费后不清理，后续所有新打开的页面都会重复收到旧事件。

### 2. 精准原子销毁（防并发误删）
```kotlin
// ❌ 危险：按 Class 粗暴删除，若并发瞬间刚写入了 event2，会把 event2 误删！
stickyEvents.remove(Event::class.java)

// ✅ 安全：ConcurrentHashMap 原子比对删除，仅当缓存中正是当前消费的实例时才删除
stickyEvents.remove(event::class.java, event)
```

---

## 四、现代生产级实现：分桶 `FlowEventBus`

采用**按事件类型分桶 + 普通/粘性物理隔离**设计，避免不同事件类型的粘性缓存互相挤出：

```kotlin
object FlowEventBus {
    // 普通事件流（replay = 0：非粘性，发完即毁，绝不倒灌）
    private val normalFlows = ConcurrentHashMap<Class<*>, MutableSharedFlow<Any>>()

    // 粘性事件流（replay = 1：仅保留最新 1 条，按类型物理隔离）
    private val stickyFlows = ConcurrentHashMap<Class<*>, MutableSharedFlow<Any>>()

    private fun getFlow(eventType: Class<*>, isSticky: Boolean): MutableSharedFlow<Any> {
        val map = if (isSticky) stickyFlows else normalFlows
        return map.getOrPut(eventType) {
            MutableSharedFlow(
                replay = if (isSticky) 1 else 0,
                extraBufferCapacity = 64,                 // 必配！否则 tryEmit 会丢事件
                onBufferOverflow = BufferOverflow.DROP_OLDEST // 防慢消费者拖垮全局总线
            )
        }
    }

    suspend fun post(event: Any) = getFlow(event::class.java, false).emit(event)
    fun tryPost(event: Any): Boolean = getFlow(event::class.java, false).tryEmit(event)

    suspend fun postSticky(event: Any) = getFlow(event::class.java, true).emit(event)
    fun tryPostSticky(event: Any): Boolean = getFlow(event::class.java, true).tryEmit(event)

    @Suppress("UNCHECKED_CAST")
    fun <T : Any> observe(eventType: Class<T>, isSticky: Boolean = false): Flow<T> =
        getFlow(eventType, isSticky).asSharedFlow() as Flow<T>

    inline fun <reified T : Any> observe(isSticky: Boolean = false): Flow<T> =
        observe(T::class.java, isSticky)

    @OptIn(ExperimentalCoroutinesApi::class)
    inline fun <reified T : Any> removeSticky() {
        stickyFlows[T::class.java]?.resetReplayCache()
    }
}
```

---

## 五、`SharedFlow` 实战五大深水坑

> [!WARNING]
> 以下 5 个坑在真实项目中极易引发线上隐蔽 Bug，务必逐条掌握：

1. **`tryEmit` 静默丢事件**：
   当 `replay = 0` 且 `extraBufferCapacity = 0`（默认）时，调用非挂起的 `tryEmit()` 会直接返回 `false` 静默丢弃事件。**必须设置 `extraBufferCapacity > 0`**。
2. **同一协程内顺序写多个 `collect` 导致后续监听永不执行**：
   `SharedFlow.collect` 是永不结束的挂起循环，多个订阅必须放在各自独立的 `launch { ... }` 中并发收集。
3. **`repeatOnLifecycle(STARTED)` 在后台会退订导致漏收普通事件**：
   页面进入 `onStop` 后收集协程被取消，此时其他页面发的普通事件会直接丢失。
   - **最佳实践**：在 `ViewModel` 的 `viewModelScope` 中收集事件并更新 `StateFlow`，UI 层通过 `collectAsStateWithLifecycle()` 渲染——既不漏消息，又不在后台刷 UI。
4. **慢消费者背压连坐**：
   若配置 `BufferOverflow.SUSPEND`，缓冲区满时慢消费者 A 会把全局 `emit()` 挂起，导致快消费者 B 也收不到消息。**全局总线应配 `DROP_OLDEST`，慢消费者自身加 `.buffer()` 或 `.conflate()` 隔离**。
5. **异常隔离 vs 结构化并发连坐**：
   - **总线级隔离**：订阅者 A 抛异常仅取消 A 的协程，**不会影响 `SharedFlow` 和其他订阅者**（而原生 RxJava `PublishSubject` 遇到 `onError` 会直接终结整条总线）。
   - **页面级连坐**：同一个 `LaunchedEffect` 里的多个 `launch`，若其中一个抛出未捕获异常会取消整个父作用域，敏感消费逻辑需在 `collect` 内做好 `try-catch`。

---

## 六、大型组件化与跨进程架构治理

### 1. 架构治理 4 条铁律
- **强类型约束**：严禁直接发送 `String`/`Int`/`Any` 等基础类型，统一使用 `data class` / `sealed interface`。
- **契约下沉**：多模块组件化项目中，跨模块事件类统一沉淀至底层公共模块（如 `core-event`），严禁业务模块互相依赖。
- **跨进程边界**：内存事件总线无法跨进程！多进程（如 `:push` 独立进程通知主进程）必须使用 **AIDL（配合 `RemoteCallbackList` 防远端进程死亡泄漏）**、`ContentProvider` + `ContentObserver` 或系统广播，到达主进程后再转为进程内 Flow。
- **R8 混淆与可测试性**：`FlowEventBus` 无需像 EventBus 那样配 `-keep` 混淆规则；若需严格单测隔离，可抽象 `interface EventBus` 通过 Hilt/Koin 注入给 ViewModel，单测时使用独立实例 + `runTest`。

### 2. 终极通信选型决策表（架构师心法）

> [!TIP]
> 高级工程师的标志不是“到处用事件总线”，而是**克制使用事件总线**，把不同语义的通信交给最合适的原语。

| 业务场景 | 典型案例 | 最优方案 | 核心理由 |
| :--- | :--- | :--- | :--- |
| **多页面共享最新状态（黑板）** | 蓝牙连接态、登录态、当前定位 | Repository 的 **`StateFlow`** | 单一数据源，后打开页面随时拿最新值，读者只看不擦 |
| **实时跨多层全局广播（喇叭）** | 401 Token 过期（注意防抖）、主题切换 | **`FlowEventBus` (`replay = 0`)** | 彻底解耦，发完即毁，无数据倒灌 |
| **1 对 1 延迟一次性任务（挂号信）** | 冷启动推送跳转、单次 Toast/指令 | **`Channel`** | 先发后收，消费一条自动出队销毁，绝不会忘删倒灌 |
| **父子页面传参 / 回传结果** | A 跳 B 传订单 ID、选择地址回传 | **Navigation 参数 / `SavedStateHandle`** | 强类型显式数据流，不污染全局 |
| **多人消费 + 历史多条不可漏** | 系统公告历史、站内信、群聊记录 | **Room 持久化消息表 + 各自已读游标（Offset）** | 事件总线无法定义“最后一个读者”，游标模型各读各的互不干扰 |
| **跨进程通信** | `:push` 进程通知主进程 | **AIDL / `ContentProvider` / 系统广播** | 进程间堆内存完全隔离 |

---

## 七、高级面试 1 分钟高分口述模板

> 1. **原理**：事件总线本质是发布-订阅 + 全局中介者，内部通过 `ConcurrentHashMap` 和 `CopyOnWriteArrayList` 维护正向回调路由表和反向反注册表，避免遍历派发时抛出 `ConcurrentModificationException`，再配合 `Handler`/线程池或协程 `Dispatcher` 完成跨线程分发。
> 2. **演进**：从 `LocalBroadcastManager`、`EventBus`（APT 替代反射扫描、`ThreadLocal` 队列）、`RxBus`、`LiveDataBus`（解决了生命周期防泄漏，但因 `mLastVersion < mVersion` 存在数据倒灌）一路演进到现代的 `SharedFlow`，实现了生命周期安全、无倒灌、线程与背压可控以及异常隔离。
> 3. **避坑与架构落地**：使用 `SharedFlow` 封装总线时必须配置 `extraBufferCapacity` 和 `DROP_OLDEST` 防止 `tryEmit` 丢消息和慢消费者阻塞；在 MVI/MVVM 架构中要克制使用事件总线——共享状态放 Repository 的 `StateFlow`，1 对 1 一次性延迟任务用 `Channel`，多人必看的历史消息走数据库加游标，跨进程走 AIDL，只有真正的全局跨层级通知才用非粘性的 `FlowEventBus`。
