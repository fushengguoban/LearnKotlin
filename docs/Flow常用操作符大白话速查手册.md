# 🧋 Kotlin Flow 常用操作符大白话速查手册（奶茶店版）

> **💡 减负秘诀**：不用死背全部 20 个！日常 Android 开发 **90% 只用这 7 个核心金刚**：
> **`map`**、**`filter`**、**`distinctUntilChanged`**、**`debounce`**、**`combine`**、**`flatMapLatest`**、**`flowOn`**（外加 **`catch`**）。
> 其余的记住下面的「奶茶店画面」，遇到场景随时查表即可！

---

## 第一组：单杯加工台（对单条数据动手脚）

### 1. `map` —— 换包装（严格 1 进 1 出）
- **🧋 奶茶店**：进 1 杯绿茶 → 加奶盖变成 1 杯奶盖绿茶。
- **📱 Android 场景**：后端 DTO 转界面 UI Model。
```kotlin
userDtoFlow.map { dto -> UserUiModel(name = dto.nickname) }
```

### 2. `filter` —— 质检筛子（留或丢）
- **🧋 奶茶店**：酸了的直接倒掉，合格的才放行。
- **📱 Android 场景**：只保留已支付订单 / 非空数据（`filterNotNull()`）/ 指定事件类型（`filterIsInstance<T>()`）。
```kotlin
orderFlow.filter { it.isPaid }
```

### 3. `transform` —— 自由老板（1 进 0 / 1 / N 出）
- **🧋 奶茶店**：把 `emit()` 交给你，进 1 张单，想吐 0 杯、1 杯还是先吐排队号再吐奶茶全听你的。
- **📱 Android 场景**：① 搜索前先发 `Loading` 再发 `Success`；② 串口/蓝牙拆包（半包吐 0 帧，粘包吐多帧）。
```kotlin
serialBytesFlow.transform { chunk ->
    val frames = assembler.append(chunk) // 可能拆出 0、1 或多帧
    for (frame in frames) emit(parseFrame(frame))
}
```

### 4. `distinctUntilChanged` / `distinctUntilChangedBy` —— 别重复喊同一句
- **🧋 奶茶店**：叫号屏正显示“5 号”，下一条还是“5 号”，就不重复播报吵人。
- **📱 Android 场景**：防止相同 UI 状态重复刷新、只监听大 `UiState` 中的某一个字段变化。
```kotlin
uiStateFlow.distinctUntilChangedBy { it.deviceName }
```

### 5. `scan` —— 实时流水账本（保留每一步累计过程）
- **🧋 奶茶店**：第 1 单 10 块 → 报“累计 10”；第 2 单 15 块 → 报“累计 25”。
- **📱 Android 场景**：实时把串口日志/聊天消息不断追加到历史列表。
```kotlin
logFlow.scan(emptyList<String>()) { history, newLog -> history + newLog }
```

---

## 第二组：控速度与背压（客人来太快，店员忙不过来怎么办？）

### 6. `debounce(300)` —— 防抖（等客人闭嘴再下单）
- **🧋 奶茶店**：客人改主意“珍珠…椰果…芋圆！”，店员不动手，**等客人闭嘴满 300ms** 才按最后说的“芋圆”做。
- **📱 Android 场景**：**搜索框输入联想**。
```kotlin
searchQueryFlow.debounce(300)
```

### 7. `sample(100)` —— 定时瞄一眼（固定节拍抽样）
- **🧋 奶茶店**：外卖 1 秒涌进 100 单，店长每 100ms 抬头瞄一眼最新单号报出来。
- **📱 Android 场景**：**蓝牙/串口 1 秒 100 次高频压力波形降频渲染**（固定 10fps 丝滑又省电）。
```kotlin
pressureWaveFlow.sample(100)
```

### 8. `throttleFirst(500)` —— 节流防连点（立刻认第 1 次，冷却期全忽略）
- **🧋 奶茶店**：客人 1 秒拍 5 下点单铃，店员立刻接第 1 下，随后 500ms 内怎么拍都无视。
- **📱 Android 场景**：**提交订单 / 支付 / 点赞防手抖连点**（官方未内置，5 行手写）：
```kotlin
fun <T> Flow<T>.throttleFirst(windowMs: Long): Flow<T> = flow {
    var lastTime = 0L
    collect { value ->
        val now = System.currentTimeMillis()
        if (now - lastTime >= windowMs) {
            lastTime = now
            emit(value)
        }
    }
}
```

### 9. `buffer()` —— 加一条 64 格出餐传送带（提速且 1 条不丢）
- **🧋 奶茶店**：收银员（快）和后厨（慢）之间加出餐架，互不等候并行干活。
- **📱 Android 场景**：串口收包与解析并行提速、批量文件处理。

### 10. `conflate()` —— 桌上只留最新 1 张单（跳过积压旧值）
- **🧋 奶茶店**：后厨忙完手头这杯，直接做桌上最新的那张，中间旧进度直接覆盖扔掉。
- **📱 Android 场景**：大文件下载进度条（`1% → 48% → 100%`）、实时温度。

### 11. `take(n)` —— 限量前 N 杯（卖完立刻拉闸关门）
- **🧋 奶茶店**：今天只卖前 3 杯，第 3 杯一出立刻停掉上游。
- **📱 Android 场景**：只听第 1 次连接成功事件就结束监听（`take(1)` / `first()`）。

#### ⏱️ 限流三兄弟一眼对比（`0ms:A, 100ms:B, 200ms:C, 800ms:D`，窗口 `300ms`）
| 操作符 | 最终输出 | 核心口诀 |
| :--- | :--- | :--- |
| **`debounce(300)`** | `C(500ms)`, `D(1100ms)` | 等停手满 300ms 发**最后一个** |
| **`sample(300)`** | `C(300ms)`, `D(900ms)` | 每 300ms 闹钟响抽**最新 1 个** |
| **`throttleFirst(300)`** | `A(0ms)`, `D(800ms)` | 立刻发**第 1 个**，冷却 300ms |

---

## 第三组：找外援拍平子流（`flatMap` 三兄弟）

> 记英文后缀秒懂：**`Concat` = 排队串行**；**`Merge` = 并发合并**；**`Latest` = 只要最新**。

| 操作符 | 🧋 奶茶店类比 | 是否保序 | 是否取消旧任务 | 📱 Android 场景 |
| :--- | :--- | :---: | :---: | :--- |
| **`flatMapConcat`** | 单人排队去隔壁拿料，做完第 1 单才跑第 2 单 | ✅ 严格保序 | ❌ | 必须按顺序执行的串口初始化指令 |
| **`flatMapMerge`** | 同时派 10 个骑手去隔壁拿料，谁先回先出谁 | ❌ 不保序（极快） | ❌ | 批量并发查询多台设备状态 |
| **`flatMapLatest`** | 刚派骑手买红茶，客人喊换绿茶，立刻叫骑手扔掉红茶改买绿茶 | 只留最新 | ✅ 掐死旧任务 | **搜索框查接口、切分类 Tab**（❌ 严禁用于支付/提交！） |

---

## 第四组：多条流水线合体（`zip` / `combine` / `merge` 三兄弟）

| 操作符 | 🧋 奶茶店类比 | 触发规则 | 📱 Android 场景 |
| :--- | :--- | :--- | :--- |
| **`zip`** | 1 杯奶茶配 1 根吸管（拉链 1 对 1 咬合，短板决定总数） | 两边都来齐新数据才配对 1 次；任一边结束即整体结束 | 并发查「头像流」+「昵称流」1 对 1 组装 `UserProfile` |
| **`combine`** | 收银机连着「单价」和「杯数」，**哪边变了总价立刻重算** | 首次各来 1 条后，**任意一边更新立刻拿另一边最新值重算** | **手机号 + 验证码控制按钮高亮**；搜索词 + 筛选开关过滤列表 |
| **`merge`** | 美团、饿了么、堂食单全汇入同一台出票机 | 不配对不组装（要求同类型），谁先来先原样吐谁 | 串口事件 + 蓝牙事件 + 模拟事件汇成统一硬件事件流 |

---

## 第五组：店里基础设施（钩子、切线程、异常兜底）

| 操作符 | 🧋 奶茶店类比 | 核心规则与用法 |
| :--- | :--- | :--- |
| **`onStart`** | 开门前先挂“营业中”牌子 | 收集刚开始时执行，常用来抢先 `emit(UiState.Loading)` |
| **`onEach`** | 装监控摄像头偷看一眼 | 打日志/埋点/存缓存，**不改变数据本身** |
| **`onEmpty`** | 一整天 0 单打烊时发条保底提醒 | 上游 0 条数据正常结束时兜底 |
| **`onCompletion`** | 每天打烊扫地（类似 `finally`） | 无论正常(`cause == null`)、异常还是取消都会跑，**只观察不吞异常** |
| **`flowOn(IO)`** | 把工序搬去二楼干活 | **分水岭：只影响它【头顶上】的操作符**，不影响它下面的！ |
| **`catch { }`** | 事故兜底赔礼道歉 | **只抓它【头顶上】的异常**，且天生放行 `CancellationException` |
| **`retryWhen`** | 失败了等一会儿再试一次 | 配合 `delay` 实现网络异常指数退避重试（`1s -> 2s -> 4s`） |
| **`launchIn(scope)`** | 一键启动营业 | `flow.onEach { ... }.launchIn(viewModelScope)` 等价于 `viewModelScope.launch { flow.collect { ... } }` |
