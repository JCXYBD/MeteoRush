package com.example.meteorush.ui

import android.annotation.SuppressLint
import android.graphics.Color
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.widget.ProgressBar
import android.widget.TextView
import androidx.fragment.app.Fragment
import com.example.meteorush.R
import com.example.meteorush.engine.GameEngine
import com.example.meteorush.engine.mode.EndlessController
import com.example.meteorush.engine.mode.StoryModeController
import com.example.meteorush.engine.mode.StoryRouteGenerator
import com.example.meteorush.engine.model.GameEvent
import com.example.meteorush.engine.model.GameMode
import com.example.meteorush.engine.model.GamePhase
import com.example.meteorush.engine.model.InputCommand
import com.example.meteorush.engine.model.RenderSnapshot
import com.example.meteorush.render.GameSurfaceView
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlin.math.roundToInt

class GameFragment : Fragment(R.layout.fragment_game), GameSurfaceView.Listener {

    private val host: AppHost
        get() = requireActivity() as AppHost

    private lateinit var mode: GameMode
    private lateinit var homePlanetId: String
    private var difficulty: Int = 2
    private var cpuLevel: Int = 1

    private lateinit var gameSurfaceView: GameSurfaceView
    private lateinit var tvPlanetName: TextView
    private lateinit var tvScore: TextView
    private lateinit var tvChain: TextView
    private lateinit var tvLaunched: TextView
    private lateinit var btnPause: MaterialButton
    private lateinit var progressStageGoal: ProgressBar
    private lateinit var progressGarbageWarn: ProgressBar
    private lateinit var btnTimeAccel: TextView

    private var storyController: StoryModeController? = null
    private var endlessController: EndlessController? = null
    private var currentEngine: GameEngine? = null
    private var currentPlanetId: String = "geolyte"
    private var sessionEndedLogged: Boolean = false
    private var dialogShownForPhase: GamePhase? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val args = requireArguments()
        mode = GameMode.valueOf(args.getString(ARG_MODE, GameMode.ENDLESS.name))
        homePlanetId = args.getString(ARG_HOME_PLANET, "geolyte")
        difficulty = args.getInt(ARG_DIFFICULTY, 2)
        cpuLevel = args.getInt(ARG_CPU_LEVEL, 1)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        gameSurfaceView = view.findViewById(R.id.gameSurfaceView)
        tvPlanetName = view.findViewById(R.id.tvPlanetName)
        tvScore = view.findViewById(R.id.tvScore)
        tvChain = view.findViewById(R.id.tvChain)
        tvLaunched = view.findViewById(R.id.tvLaunched)
        btnPause = view.findViewById(R.id.btnPause)
        progressStageGoal = view.findViewById(R.id.progressStageGoal)
        progressGarbageWarn = view.findViewById(R.id.progressGarbageWarn)
        btnTimeAccel = view.findViewById(R.id.btnTimeAccel)

        btnPause.setOnClickListener {
            host.audioManager.playClick()
            gameSurfaceView.sendCommand(InputCommand.SetPaused(true))
            showPauseDialog()
        }

        btnTimeAccel.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    gameSurfaceView.sendCommand(InputCommand.SetTimeAccel(true))
                    btnTimeAccel.setBackgroundColor(Color.parseColor("#00ACC1"))
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    gameSurfaceView.sendCommand(InputCommand.SetTimeAccel(false))
                    btnTimeAccel.setBackgroundColor(Color.parseColor("#1E3A5F"))
                    true
                }
                else -> false
            }
        }

        startNewRun()
    }

    private fun startNewRun() {
        if (mode == GameMode.STORY) {
            val route = StoryRouteGenerator().generate(
                enabledPlanets = host.planetRepository.getEnabledPlanets(),
                homePlanetId = homePlanetId,
                unlockedPlanetIds = host.saveRepository.getUnlockedPlanetIds(),
                difficulty = difficulty,
                cpuLevel = cpuLevel
            )
            val ctrl = StoryModeController(route)
            storyController = ctrl
            endlessController = null
            progressStageGoal.visibility = View.VISIBLE
            bindAndStartEngine(ctrl.createEngineForCurrentStage())
        } else {
            val planet = host.planetRepository.getById(homePlanetId)
            val ctrl = EndlessController(planet = planet, difficulty = difficulty, cpuLevel = cpuLevel)
            endlessController = ctrl
            storyController = null
            progressStageGoal.visibility = View.GONE
            bindAndStartEngine(ctrl.createEngine())
        }
    }

    private fun bindAndStartEngine(engine: GameEngine) {
        currentEngine = engine
        currentPlanetId = engine.state.planet.id
        sessionEndedLogged = false
        dialogShownForPhase = null
        engine.start(populateInitialBoard = true)

        val planet = engine.state.planet
        val stagePrefix = storyController?.let { "第${it.currentStage.stageIndex}/5关 · " } ?: ""
        tvPlanetName.text = "$stagePrefix${planet.nameEn} · ${planet.nameZh}"
        progressGarbageWarn.progress = 0

        host.analyticsLogger.logSessionStart(mode, planet.id, difficulty, cpuLevel)
        gameSurfaceView.bindEngine(engine, this)
    }

    override fun onResume() {
        super.onResume()
        gameSurfaceView.onHostResume()
    }

    override fun onPause() {
        gameSurfaceView.onHostPause()
        super.onPause()
    }

    override fun onHudUpdate(snapshot: RenderSnapshot) {
        val act = activity ?: return
        act.runOnUiThread {
            if (!isAdded) return@runOnUiThread
            tvScore.text = "SCORE ${snapshot.score}"
            tvChain.text = "CHAIN x${snapshot.currentChain}"
            val target = snapshot.stageTargetLaunched
            if (target != null) {
                tvLaunched.text = "目标 ${snapshot.totalLaunched} / $target"
                progressStageGoal.progress = ((snapshot.totalLaunched.toFloat() / target) * 100f)
                    .roundToInt().coerceIn(0, 100)
            } else {
                tvLaunched.text = "LAUNCHED ${snapshot.totalLaunched}"
            }

            val warn = snapshot.garbageWarningRatio
            progressGarbageWarn.progress = if (warn != null) (warn * 100f).roundToInt().coerceIn(5, 100) else 0

            if (snapshot.phase == GamePhase.STAGE_CLEAR && dialogShownForPhase != GamePhase.STAGE_CLEAR) {
                dialogShownForPhase = GamePhase.STAGE_CLEAR
                handleStageClear()
            } else if (snapshot.phase == GamePhase.NOVA_OVER && dialogShownForPhase != GamePhase.NOVA_OVER) {
                dialogShownForPhase = GamePhase.NOVA_OVER
                handleNovaOver()
            }
        }
    }

    override fun onGameEvents(events: List<GameEvent>) {
        for (event in events) {
            host.audioManager.handleGameEvent(event)
            host.hapticManager.handleGameEvent(event)
            host.analyticsLogger.logGameEvent(currentPlanetId, event)
        }
    }

    private fun showPauseDialog() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("游戏已暂停")
            .setCancelable(false)
            .setPositiveButton("继续游玩") { _, _ ->
                host.audioManager.playClick()
                gameSurfaceView.sendCommand(InputCommand.SetPaused(false))
            }
            .setNeutralButton("重新开始") { _, _ ->
                host.audioManager.playClick()
                logQuitIfNeeded()
                startNewRun()
            }
            .setNegativeButton("返回主菜单") { _, _ ->
                host.audioManager.playClick()
                logQuitIfNeeded()
                host.openMenu()
            }
            .show()
    }

    private fun handleStageClear() {
        val engine = currentEngine ?: return
        val ctrl = storyController ?: return
        logSessionEndOnce("win", engine)

        val outcome = ctrl.onCurrentStageCleared(host.saveRepository.getUnlockedPlanetIds())
        if (!outcome.isStoryCompleted) {
            val nextPlanet = ctrl.route.stages[ctrl.currentStageIndex + 1].planet
            val msg = buildString {
                appendLine("本关已通关！连胜奖励：+${outcome.consecutiveStageBonus}")
                appendLine("当前总分：${ctrl.scoreState.displayScore}")
                appendLine()
                appendLine("下一关（第 ${ctrl.currentStageIndex + 2} / 5 关）：")
                appendLine("${nextPlanet.nameEn} · ${nextPlanet.nameZh}（${nextPlanet.gridWidth} 列）")
                append(nextPlanet.quirkSummary)
            }
            MaterialAlertDialogBuilder(requireContext())
                .setTitle("STAGE ${outcome.stageIndex} CLEAR!")
                .setMessage(msg)
                .setCancelable(false)
                .setPositiveButton("前往下一星球") { _, _ ->
                    host.audioManager.playClick()
                    bindAndStartEngine(ctrl.advanceToNextStage())
                }
                .show()
        } else {
            val newlyUnlocked = host.saveRepository.unlockPlanets(outcome.planetIdsToUnlock)
            host.saveRepository.markStoryClearedOnce()
            val finalScore = ctrl.scoreState.resultDisplayScore
            val isNewBest = host.saveRepository.recordHighScore(GameMode.STORY, homePlanetId, difficulty, finalScore)
            val unlockedNames = newlyUnlocked.map { id ->
                val p = host.planetRepository.getById(id)
                "${p.nameEn} · ${p.nameZh}"
            }
            val msg = buildString {
                appendLine("恭喜击败 Boss 陨石母星 Meteo！")
                appendLine("最终得分：$finalScore ${if (isNewBest) "(新纪录!)" else ""}")
                appendLine("连胜奖：+${outcome.consecutiveStageBonus} | Boss 奖：+${outcome.bossClearBonus}")
                if (unlockedNames.isNotEmpty()) {
                    appendLine()
                    appendLine("🎉 新解锁星球：")
                    unlockedNames.forEach { appendLine("• $it") }
                }
            }
            MaterialAlertDialogBuilder(requireContext())
                .setTitle("STORY MODE 通关！")
                .setMessage(msg)
                .setCancelable(false)
                .setPositiveButton("返回主菜单") { _, _ ->
                    host.audioManager.playClick()
                    host.openMenu()
                }
                .setNeutralButton("再开一局") { _, _ ->
                    host.audioManager.playClick()
                    startNewRun()
                }
                .show()
        }
    }

    private fun handleNovaOver() {
        val engine = currentEngine ?: return
        logSessionEndOnce("nova", engine)

        val ctrl = storyController
        if (ctrl != null) {
            val msg = "第 ${ctrl.currentStage.stageIndex} 关触发 Planet Nova！\n" +
                "当前总分：${ctrl.scoreState.displayScore}\n" +
                "选择续关将使当前分数减半（+1）并重置连胜奖励。"
            MaterialAlertDialogBuilder(requireContext())
                .setTitle("PLANET NOVA")
                .setMessage(msg)
                .setCancelable(false)
                .setPositiveButton("续关重战本关") { _, _ ->
                    host.audioManager.playClick()
                    bindAndStartEngine(ctrl.continueCurrentStage())
                }
                .setNegativeButton("放弃并返回菜单") { _, _ ->
                    host.audioManager.playClick()
                    host.openMenu()
                }
                .show()
        } else {
            val summary = endlessController?.summarize(engine)
            val finalScore = summary?.score ?: engine.scoreState.resultDisplayScore
            val isNewBest = host.saveRepository.recordHighScore(GameMode.ENDLESS, homePlanetId, difficulty, finalScore)
            val msg = buildString {
                appendLine("最终得分：$finalScore ${if (isNewBest) "(新纪录!)" else ""}")
                appendLine("最高连击：x${engine.scoreState.maxChain}")
                appendLine("累计发射：${engine.scoreState.totalLaunched} 块")
                append("存活时长：${"%.1f".format(engine.state.elapsedSec)} 秒")
            }
            MaterialAlertDialogBuilder(requireContext())
                .setTitle("PLANET NOVA · 结算")
                .setMessage(msg)
                .setCancelable(false)
                .setPositiveButton("再来一局") { _, _ ->
                    host.audioManager.playClick()
                    startNewRun()
                }
                .setNegativeButton("返回主菜单") { _, _ ->
                    host.audioManager.playClick()
                    host.openMenu()
                }
                .show()
        }
    }

    private fun logQuitIfNeeded() {
        val engine = currentEngine ?: return
        logSessionEndOnce("quit", engine)
    }

    private fun logSessionEndOnce(result: String, engine: GameEngine) {
        if (sessionEndedLogged) return
        sessionEndedLogged = true
        host.analyticsLogger.logSessionEnd(
            planetId = engine.state.planet.id,
            result = result,
            durationSec = engine.state.elapsedSec,
            score = engine.scoreState.resultDisplayScore,
            maxChain = engine.scoreState.maxChain,
            totalLaunched = engine.scoreState.totalLaunched
        )
    }

    companion object {
        private const val ARG_MODE = "arg_mode"
        private const val ARG_HOME_PLANET = "arg_home_planet"
        private const val ARG_DIFFICULTY = "arg_difficulty"
        private const val ARG_CPU_LEVEL = "arg_cpu_level"

        fun newInstance(
            mode: GameMode,
            homePlanetId: String,
            difficulty: Int,
            cpuLevel: Int
        ): GameFragment = GameFragment().apply {
            arguments = Bundle().apply {
                putString(ARG_MODE, mode.name)
                putString(ARG_HOME_PLANET, homePlanetId)
                putInt(ARG_DIFFICULTY, difficulty)
                putInt(ARG_CPU_LEVEL, cpuLevel)
            }
        }
    }
}
