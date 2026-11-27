package com.example.testdome.smartMvi

import kotlinx.coroutines.delay

/**
 * @author wanglei
 * @date 2026/11/19 15:17
 * @Description：【用法样板二 · 裁判层】重业务页面的标准状态机写法
 *
 * 完整演示 BaseMviViewModel 在复杂页面的四大核心用法：
 * 1. [createInitialState] 安全访问构造参数 `hardware.loadDefaultCountdownSeconds()`（因双重 lazy 不会空指针）；
 * 2. [AlcoholStage] 密封接口消除散乱布尔值 + 派生属性 `stepBarIndex` / `isCountdownPaused` 自动同步；
 * 3. [launchJob] 命名槽位统一托管【串口流 + 15s倒计时 + 吹气进度动画 + 管理员密码核验防连点】，告别一堆 Job? 变量；
 * 4. [setStateIf] 阶段守卫确保 50ms 吹气动画绝不会意外覆盖刚刚产出的 Passed / FailedNeedAdmin 终态。
 */

enum class AlcoholResultLevel { PASS, DRINK_WARNING, DRUNK_DANGER }

/** 核心阶段状态机（互斥阶段全部收敛于此，非法组合在编译期即不可能出现） */
sealed interface AlcoholStage {
    /** 等待吹气（gasDetected=true 表示已嗅探到气体，倒计时将自动暂停） */
    data class WaitingForBlow(val gasDetected: Boolean = false, val tip: String = "请对准吹气口持续吹气") :
        AlcoholStage

    /** 正在吹气检测中，自带实时进度 0f..1f */
    data class Blowing(val progress: Float) : AlcoholStage

    /** 检测合格 */
    data class Passed(val displayValue: String) : AlcoholStage

    /** 饮酒超标拦截（自带超标值、等级与管理员核验加载态） */
    data class FailedNeedAdmin(
        val displayValue: String,
        val level: AlcoholResultLevel,
        val isVerifying: Boolean = false,
        val verifyError: String? = null
    ) : AlcoholStage
}

data class AlcoholUiState(
    val stage: AlcoholStage = AlcoholStage.WaitingForBlow(),
    val countdownSeconds: Int = 15,
    val workflowStepText: String = "2/3 酒测核验"
) {
    /** 派生属性 1：底部步骤条索引，由 stage 自动计算，永远不会不同步 */
    val stepBarIndex: Int
        get() = when (stage) {
            is AlcoholStage.WaitingForBlow -> 0
            is AlcoholStage.Blowing -> 1
            is AlcoholStage.Passed, is AlcoholStage.FailedNeedAdmin -> 2
        }

    /** 派生属性 2：倒计时是否暂停，由 stage 自动计算，全类无需手动赋值 */
    val isCountdownPaused: Boolean
        get() = when (stage) {
            is AlcoholStage.WaitingForBlow -> stage.gasDetected
            is AlcoholStage.Blowing,
            is AlcoholStage.Passed,
            is AlcoholStage.FailedNeedAdmin -> true
        }
}

class AlcoholViewModel(
    private val hardware: AlcoholHardwareController = AlcoholHardwareController()
) : BaseMviViewModel<AlcoholUiState>() {

    companion object {
        const val ROUTE_HOME = "home"
        const val ROUTE_SIGN_SUCCESS = "sign_success"

        // 所有并发协程通过常量 Key 托管在基类中，彻底告别手写一堆 var xxxJob: Job? = null
        private const val JOB_SENSOR = "job_sensor_stream"
        private const val JOB_COUNTDOWN = "job_page_countdown"
        private const val JOB_BLOW_ANIM = "job_blow_progress"
        private const val JOB_VERIFY_ADMIN = "job_verify_admin"
        private const val JOB_SIMULATE = "job_simulate_blow"
    }

    override fun createInitialState(): AlcoholUiState {
        // ✅ 因为基类 uiState 使用了双重 by lazy，这里可以 100% 安全调用构造函数注入的 hardware！
        return AlcoholUiState(
            countdownSeconds = hardware.loadDefaultCountdownSeconds(),
            workflowStepText = "2/3 酒测核验"
        )
    }

    // ==================== 1. 生命周期与外部交互方法 ====================

    /** 页面可见时启动：同时开启【传感器监听】与【页面倒计时】两个受管任务 */
    fun startSession() {
        if (state.stage is AlcoholStage.Passed || state.stage is AlcoholStage.FailedNeedAdmin) return

        hardware.playVoiceAndLight("请开始吹气进行酒精检测")

        // cancelPrevious = true：若重复进入，自动取消旧流并重开新流
        launchJob(key = JOB_SENSOR, cancelPrevious = true) {
            hardware.sensorEvents.collect(::onHardwareEvent)
        }

        startCountdownTimer()
    }

    /** 页面不可见/销毁时：一行 cancelAllJobs() 停掉串口、倒计时、动画全部协程！ */
    fun stopSession() {
        cancelAllJobs()
        hardware.releaseHardware()
    }

    /** 重置重新测试 */
    fun resetSession() {
        cancelAllJobs()
        setState {
            AlcoholUiState(
                stage = AlcoholStage.WaitingForBlow(),
                countdownSeconds = hardware.loadDefaultCountdownSeconds(),
                workflowStepText = workflowStepText
            )
        }
        startSession()
    }

    /** 管理员输入密码放行（cancelPrevious = false 自动防连点！） */
    fun submitAdminCode(code: String) {
        val currentStage = state.stage as? AlcoholStage.FailedNeedAdmin ?: return
        if (code.isBlank()) {
            setState { copy(stage = currentStage.copy(verifyError = "请输入管理员核验码（测试码：8888）")) }
            return
        }

        launchJob(
            key = JOB_VERIFY_ADMIN,
            cancelPrevious = false,
            onError = { err ->
                setStateIf({ it.stage is AlcoholStage.FailedNeedAdmin }) {
                    val s = stage as AlcoholStage.FailedNeedAdmin
                    copy(stage = s.copy(isVerifying = false, verifyError = err.message ?: "核验异常"))
                }
            }
        ) {
            setState { copy(stage = currentStage.copy(isVerifying = true, verifyError = null)) }
            val passed = hardware.verifyAdminCodeRemote(code)
            if (passed) {
                hardware.playVoiceAndLight("管理员核验通过")
                navigate(ROUTE_HOME)
            } else {
                setStateIf({ it.stage is AlcoholStage.FailedNeedAdmin }) {
                    val s = stage as AlcoholStage.FailedNeedAdmin
                    copy(stage = s.copy(isVerifying = false, verifyError = "管理码错误，请输入 8888"))
                }
            }
        }
    }

    fun backHome() = navigate(ROUTE_HOME)

    // ---- 供演示界面按钮触发模拟传感器信号 ----
    fun mockNormalPassBlow() {
        launchJob(key = JOB_SIMULATE, cancelPrevious = true) {
            hardware.simulateFullBlowProcess(targetMg = 0.0)
        }
    }

    fun mockDrunkFailBlow() {
        launchJob(key = JOB_SIMULATE, cancelPrevious = true) {
            hardware.simulateFullBlowProcess(targetMg = 96.5)
        }
    }

    fun mockInterruptBlow() {
        cancelJob(JOB_SIMULATE)
        hardware.simulateBlowInterrupted()
    }

    // ==================== 2. 内部状态机编排 ====================

    private fun startCountdownTimer() {
        launchJob(key = JOB_COUNTDOWN, cancelPrevious = true) {
            while (state.countdownSeconds > 0) {
                delay(1000L)
                // 当派生属性 isCountdownPaused 为 true（如检测到气体、吹气中、已出结果）时，不扣减秒数！
                if (!state.isCountdownPaused) {
                    val nextSec = state.countdownSeconds - 1
                    setState { copy(countdownSeconds = nextSec) }
                    if (nextSec <= 0) {
                        navigate(ROUTE_HOME)
                        break
                    }
                }
            }
        }
    }

    private fun onHardwareEvent(event: AlcoholHardwareEvent) {
        when (event) {
            AlcoholHardwareEvent.GasDetected -> {
                hardware.playVoiceAndLight("滴滴滴：检测到气体")
                setStateIf({ it.stage is AlcoholStage.WaitingForBlow }) {
                    copy(stage = AlcoholStage.WaitingForBlow(gasDetected = true, tip = "已检测到气体，请继续用力吹气..."))
                }
            }

            AlcoholHardwareEvent.BlowingStarted -> {
                hardware.playVoiceAndLight("滴——开始采样")
                startBlowProgressJob()
            }

            is AlcoholHardwareEvent.BlowFault -> {
                cancelJob(JOB_BLOW_ANIM)
                hardware.playVoiceAndLight("吹气中断，请重试")
                // 回到 WaitingForBlow(gasDetected = false)，派生属性 isCountdownPaused 自动变回 false 恢复倒计时！
                setState {
                    copy(stage = AlcoholStage.WaitingForBlow(gasDetected = false, tip = event.reason))
                }
            }

            is AlcoholHardwareEvent.Measured -> {
                // 拿到最终测量结果，立刻切断传感器流、倒计时与进度动画
                cancelJob(JOB_SENSOR)
                cancelJob(JOB_BLOW_ANIM)
                cancelJob(JOB_COUNTDOWN)

                val (displayStr, level) = hardware.evaluateResult(event.mgPer100ml)
                if (level == AlcoholResultLevel.PASS) {
                    hardware.playVoiceAndLight("检测合格：$displayStr mg/100ml")
                    setState { copy(stage = AlcoholStage.Passed(displayStr)) }
                    launchJob("auto_jump_success", cancelPrevious = true) {
                        delay(1500L)
                        navigate(ROUTE_SIGN_SUCCESS, param = displayStr)
                    }
                } else {
                    hardware.playVoiceAndLight("饮酒超标告警：$displayStr mg/100ml")
                    setState {
                        copy(stage = AlcoholStage.FailedNeedAdmin(displayValue = displayStr, level = level))
                    }
                }
            }
        }
    }

    private fun startBlowProgressJob() {
        launchJob(key = JOB_BLOW_ANIM, cancelPrevious = true) {
            val totalSteps = 30
            for (step in 1..totalSteps) {
                // ✅ 使用 setStateIf 阶段守卫：只有还在等待或吹气阶段才更新进度，绝不覆盖 Passed / FailedNeedAdmin！
                setStateIf({
                    it.stage is AlcoholStage.WaitingForBlow || it.stage is AlcoholStage.Blowing
                }) {
                    copy(stage = AlcoholStage.Blowing(progress = step.toFloat() / totalSteps))
                }
                delay(50L)
            }
        }
    }
}
